package com.arzh.vexor.workload;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * The one shared, bounded background executor for Vexor modules.
 *
 * <p>Why shared: every module spawning its own pool oversubscribes a
 * low-end CPU and hides total queue depth. One scheduler gives one bound,
 * one priority order, and one set of metrics (see {@link #metrics()}).
 * Chunk-meshing executors in {@code taskflow}/{@code flowsched} are
 * separate on purpose - they are latency-critical pipelines with their
 * own ticket semantics, not general background work.
 *
 * <p>Semantics:
 * <ul>
 *   <li>Priority order HIGH &gt; NORMAL &gt; LOW &gt; DEFERRED, FIFO within
 *       a priority. A running task is never preempted.</li>
 *   <li>The queue is bounded ({@link SchedulerConfig#queueCapacity()});
 *       overflow follows the configured {@link BackpressurePolicy} and
 *       never throws into the submitter.</li>
 *   <li>{@link TaskPriority#DEFERRED} work can be paused wholesale with
 *       {@link #setDeferredEnabled(boolean)} (e.g. under memory pressure);
 *       it stays queued, it is not dropped.</li>
 *   <li>Worker threads are daemons, so a forgotten shutdown cannot keep
 *       the JVM alive.</li>
 *   <li>A task that throws ends {@link TaskState#FAILED}; the worker
 *       survives and the failure is on the handle and in metrics.</li>
 * </ul>
 *
 * <p>Pure Java, no Minecraft types: unit-testable off-game.
 */
public final class TaskScheduler implements AutoCloseable {

    private final SchedulerConfig config;
    private final Consumer<String> logger;
    private final Thread[] workers;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition workAvailable = lock.newCondition();
    /** Guarded by lock. Ordered best-first; eligibility checked on pick. */
    private final PriorityQueue<TaskHandle<?>> queue = new PriorityQueue<>(
            (a, b) -> {
                int byPriority = Integer.compare(a.priority().ordinal(), b.priority().ordinal());
                return byPriority != 0 ? byPriority : Long.compare(a.sequence, b.sequence);
            });

    private final AtomicLong nextId = new AtomicLong(1);
    private final AtomicLong nextSequence = new AtomicLong();
    private final AtomicLong submitted = new AtomicLong();
    private final AtomicLong completed = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong cancelled = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong totalRunNanos = new AtomicLong();
    private final AtomicLong totalWaitNanos = new AtomicLong();

    // Guarded by lock.
    private int running;
    private boolean accepting = true;
    private boolean drainOnShutdown = true;
    private volatile boolean deferredEnabled = true;

    public TaskScheduler(SchedulerConfig config) {
        this(config, message -> { });
    }

    public TaskScheduler(SchedulerConfig config, Consumer<String> logger) {
        this.config = Objects.requireNonNull(config, "config");
        this.logger = logger != null ? logger : message -> { };
        this.workers = new Thread[config.workerCount()];
        for (int i = 0; i < workers.length; i++) {
            Thread worker = new Thread(this::workerLoop, config.threadNamePrefix() + "-" + i);
            worker.setDaemon(true);
            workers[i] = worker;
            worker.start();
        }
    }

    public SchedulerConfig config() { return config; }

    // ---- submission ------------------------------------------------------

    public TaskHandle<Void> submit(String name, TaskPriority priority, Runnable task) {
        Objects.requireNonNull(task, "task");
        return submitCallable(name, priority, () -> { task.run(); return null; }, 0L);
    }

    public TaskHandle<Void> submit(String name, Runnable task) {
        return submit(name, TaskPriority.NORMAL, task);
    }

    public <T> TaskHandle<T> submitCallable(String name, TaskPriority priority, Callable<T> task) {
        return submitCallable(name, priority, task, 0L);
    }

    /** Submits a task that becomes eligible after {@code delay}. */
    public TaskHandle<Void> schedule(String name, TaskPriority priority,
                                     Runnable task, long delay, TimeUnit unit) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(unit, "unit");
        long notBefore = System.nanoTime() + unit.toNanos(Math.max(0L, delay));
        return submitCallable(name, priority, () -> { task.run(); return null; }, notBefore);
    }

    private <T> TaskHandle<T> submitCallable(String name, TaskPriority priority,
                                             Callable<T> task, long notBeforeNanos) {
        Objects.requireNonNull(task, "task");
        TaskHandle<T> handle = new TaskHandle<>(nextId.getAndIncrement(),
                name == null || name.isBlank() ? "unnamed" : name,
                priority != null ? priority : TaskPriority.NORMAL,
                task, nextSequence.getAndIncrement(), notBeforeNanos);
        handle.owner = this;
        submitted.incrementAndGet();

        boolean callerRuns = false;
        lock.lock();
        try {
            if (!accepting) {
                rejectLocked(handle, "scheduler shut down");
                return handle;
            }
            if (queue.size() >= config.queueCapacity()) {
                switch (config.backpressure()) {
                    case REJECT -> {
                        rejectLocked(handle, "queue full (" + config.queueCapacity() + ")");
                        return handle;
                    }
                    case DROP_LOWEST_PRIORITY -> {
                        TaskHandle<?> victim = lowestPriorityQueuedLocked();
                        if (victim == null
                                || handle.priority().ordinal() >= victim.priority().ordinal()) {
                            rejectLocked(handle, "queue full, nothing lower to drop");
                            return handle;
                        }
                        queue.remove(victim);
                        victim.finish(TaskState.DROPPED, null, null);
                        dropped.incrementAndGet();
                        logger.accept("TaskScheduler dropped " + victim
                                + " to admit " + handle);
                    }
                    case CALLER_RUNS -> callerRuns = true;
                }
            }
            if (!callerRuns) {
                queue.offer(handle);
                workAvailable.signal();
                return handle;
            }
        } finally {
            lock.unlock();
        }
        // CALLER_RUNS: outside the lock so the task may submit more work.
        runTask(handle);
        return handle;
    }

    private void rejectLocked(TaskHandle<?> handle, String reason) {
        handle.finish(TaskState.REJECTED, null, null);
        rejected.incrementAndGet();
        logger.accept("TaskScheduler rejected " + handle + ": " + reason);
    }

    /** Lowest priority queued task; newest first within that priority. */
    private TaskHandle<?> lowestPriorityQueuedLocked() {
        TaskHandle<?> worst = null;
        for (TaskHandle<?> candidate : queue) {
            if (worst == null
                    || candidate.priority().ordinal() > worst.priority().ordinal()
                    || (candidate.priority() == worst.priority()
                        && candidate.sequence > worst.sequence)) {
                worst = candidate;
            }
        }
        return worst;
    }

    // ---- cancellation ------------------------------------------------------

    boolean cancel(TaskHandle<?> handle, boolean mayInterrupt) {
        Thread toInterrupt = null;
        lock.lock();
        try {
            if (handle.state() == TaskState.QUEUED) {
                queue.remove(handle);
                handle.finish(TaskState.CANCELLED, null, null);
                cancelled.incrementAndGet();
                workAvailable.signalAll();
                return true;
            }
            if (handle.state() == TaskState.RUNNING && mayInterrupt) {
                handle.cancelRequested = true;
                toInterrupt = handle.runner;
            } else {
                return false;
            }
        } finally {
            lock.unlock();
        }
        if (toInterrupt != null) toInterrupt.interrupt();
        return true;
    }

    /** Cancels every queued task of one priority. Returns how many. */
    public int cancelQueued(TaskPriority priority) {
        List<TaskHandle<?>> victims = new ArrayList<>();
        lock.lock();
        try {
            queue.removeIf(handle -> {
                if (handle.priority() == priority) {
                    victims.add(handle);
                    return true;
                }
                return false;
            });
            for (TaskHandle<?> victim : victims) {
                victim.finish(TaskState.CANCELLED, null, null);
            }
            cancelled.addAndGet(victims.size());
            if (!victims.isEmpty()) workAvailable.signalAll();
        } finally {
            lock.unlock();
        }
        return victims.size();
    }

    // ---- deferred gate -----------------------------------------------------

    /**
     * Pauses/resumes {@link TaskPriority#DEFERRED} work. Paused tasks stay
     * queued (and still count against the bound). Intended for pressure
     * signals, e.g. ChronicBrain pausing background work while memory is
     * tight.
     */
    public void setDeferredEnabled(boolean enabled) {
        lock.lock();
        try {
            deferredEnabled = enabled;
            workAvailable.signalAll();
        } finally {
            lock.unlock();
        }
    }

    public boolean isDeferredEnabled() { return deferredEnabled; }

    // ---- metrics -----------------------------------------------------------

    public SchedulerMetrics metrics() {
        EnumMap<TaskPriority, Integer> byPriority = new EnumMap<>(TaskPriority.class);
        int queuedNow;
        int runningNow;
        boolean shutdownNow;
        lock.lock();
        try {
            queuedNow = queue.size();
            runningNow = running;
            shutdownNow = !accepting;
            for (TaskHandle<?> handle : queue) {
                byPriority.merge(handle.priority(), 1, Integer::sum);
            }
        } finally {
            lock.unlock();
        }
        return new SchedulerMetrics(submitted.get(), completed.get(), failed.get(),
                cancelled.get(), rejected.get(), dropped.get(),
                queuedNow, runningNow, config.workerCount(), config.queueCapacity(),
                deferredEnabled, shutdownNow,
                totalRunNanos.get(), totalWaitNanos.get(), byPriority);
    }

    // ---- lifecycle ---------------------------------------------------------

    public boolean isShutdown() {
        lock.lock();
        try { return !accepting; } finally { lock.unlock(); }
    }

    /**
     * Stops accepting work and lets queued tasks drain. Idempotent.
     * Workers exit once the queue is empty.
     */
    public void shutdown() {
        lock.lock();
        try {
            if (!accepting) return;
            accepting = false;
            drainOnShutdown = true;
            deferredEnabled = true; // drain must not stall on the deferred gate
            workAvailable.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Stops accepting work, cancels everything still queued, and interrupts
     * running tasks. Returns the handles that never ran. Idempotent.
     */
    public List<TaskHandle<?>> shutdownNow() {
        List<TaskHandle<?>> neverRan = new ArrayList<>();
        lock.lock();
        try {
            accepting = false;
            drainOnShutdown = false;
            TaskHandle<?> handle;
            while ((handle = queue.poll()) != null) {
                handle.finish(TaskState.CANCELLED, null, null);
                cancelled.incrementAndGet();
                neverRan.add(handle);
            }
            workAvailable.signalAll();
        } finally {
            lock.unlock();
        }
        for (Thread worker : workers) worker.interrupt();
        return neverRan;
    }

    /** Waits for all workers to exit after shutdown. */
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        for (Thread worker : workers) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) return !worker.isAlive();
            worker.join(Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remaining)));
            if (worker.isAlive()) return false;
        }
        return true;
    }

    @Override
    public void close() {
        shutdownNow();
    }

    // ---- workers -------------------------------------------------------------

    private void workerLoop() {
        while (true) {
            TaskHandle<?> next;
            lock.lock();
            try {
                while (true) {
                    next = pickEligibleLocked();
                    if (next != null) {
                        queue.remove(next);
                        running++;
                        break;
                    }
                    if (!accepting && (queue.isEmpty() || !drainOnShutdown)) return;
                    long waitNanos = nanosUntilEligibleLocked();
                    try {
                        if (waitNanos < 0) workAvailable.await();
                        else if (waitNanos > 0) workAvailable.awaitNanos(waitNanos);
                    } catch (InterruptedException e) {
                        // shutdownNow interrupts; loop re-checks state.
                        if (!accepting && !drainOnShutdown) return;
                    }
                }
            } finally {
                lock.unlock();
            }
            runTask(next);
            lock.lock();
            try {
                running--;
                workAvailable.signalAll();
            } finally {
                lock.unlock();
            }
        }
    }

    /** Best eligible task, or null. Eligible = delay passed, deferred gate open. */
    private TaskHandle<?> pickEligibleLocked() {
        long now = System.nanoTime();
        TaskHandle<?> best = null;
        for (TaskHandle<?> candidate : queue) {
            if (candidate.notBeforeNanos > now) continue;
            if (candidate.priority() == TaskPriority.DEFERRED && !deferredEnabled) continue;
            if (best == null
                    || candidate.priority().ordinal() < best.priority().ordinal()
                    || (candidate.priority() == best.priority()
                        && candidate.sequence < best.sequence)) {
                best = candidate;
            }
        }
        return best;
    }

    /** Nanos until the next delayed task is eligible, or -1 to wait for a signal. */
    private long nanosUntilEligibleLocked() {
        long now = System.nanoTime();
        long earliest = Long.MAX_VALUE;
        for (TaskHandle<?> candidate : queue) {
            if (candidate.priority() == TaskPriority.DEFERRED && !deferredEnabled) continue;
            if (candidate.notBeforeNanos > now) {
                earliest = Math.min(earliest, candidate.notBeforeNanos);
            }
        }
        return earliest == Long.MAX_VALUE ? -1L : Math.max(1L, earliest - now);
    }

    private <T> void runTask(TaskHandle<T> handle) {
        if (!handle.transition(TaskState.QUEUED, TaskState.RUNNING)) return;
        handle.runner = Thread.currentThread();
        long start = System.nanoTime();
        totalWaitNanos.addAndGet(Math.max(0L, start - handle.submitNanos));
        try {
            T value = handle.work.call();
            if (handle.cancelRequested && Thread.currentThread().isInterrupted()) {
                cancelled.incrementAndGet();
                handle.finish(TaskState.CANCELLED, null, null);
            } else {
                completed.incrementAndGet();
                handle.finish(TaskState.COMPLETED, value, null);
            }
        } catch (Throwable t) {
            if (handle.cancelRequested
                    && (causedByInterrupt(t)
                        || Thread.currentThread().isInterrupted())) {
                cancelled.incrementAndGet();
                handle.finish(TaskState.CANCELLED, null, null);
            } else {
                failed.incrementAndGet();
                handle.finish(TaskState.FAILED, null, t);
                logger.accept("TaskScheduler task failed: " + handle + " -> " + t);
            }
        } finally {
            totalRunNanos.addAndGet(System.nanoTime() - start);
            handle.runner = null;
            // Clear a late interrupt so this worker does not spin on it.
            Thread.interrupted();
        }
    }

    /** True if the failure chain contains an interrupt (often wrapped). */
    private static boolean causedByInterrupt(Throwable t) {
        for (Throwable current = t; current != null; current = current.getCause()) {
            if (current instanceof InterruptedException) return true;
            if (current.getCause() == current) break;
        }
        return false;
    }
}
