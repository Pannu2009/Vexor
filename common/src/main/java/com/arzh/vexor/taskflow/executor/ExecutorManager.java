package com.arzh.vexor.taskflow.executor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * A prioritized task pool: a fixed set of worker threads plus one urgent
 * thread that only takes priority-0 work.
 *
 * <p>Tasks declare {@link LockToken}s; a task starts only when all of its
 * tokens are free, and equal tokens are never held by two running tasks
 * at once. A task blocked on locks parks without occupying a thread and
 * is re-queued when its tokens free up.
 *
 * <p>Threads start in the constructor. Each thread receives a default
 * name and daemon status before its initializer runs, so an initializer
 * may override either.
 */
public class ExecutorManager {

    private static final int DEFAULT_PRIORITY_COUNT = 128;

    private final BucketTaskPriorityQueue workQueue;
    private final WorkerThread[] workerThreads;
    private final UrgentWorkerThread urgentThread;
    private final AtomicBoolean shutdown = new AtomicBoolean(false);

    /** Semaphore workers wait on; releasing it spuriously is harmless. */
    public final Semaphore waitObj = new Semaphore(0);
    final Semaphore urgentWakeup = new Semaphore(0);
    /** Workers currently executing a priority-0 task. */
    final AtomicInteger p0Workers = new AtomicInteger(0);

    // Lock bookkeeping, guarded by lockMonitor. heldTokens maps a token
    // to its owning (running or lock-reserved) task; lockWaiters are
    // parked tasks in arrival order.
    private final Object lockMonitor = new Object();
    private final Map<LockToken, Task> heldTokens = new ConcurrentHashMap<>();
    private final Set<Task> lockWaiters = new LinkedHashSet<>();

    public ExecutorManager(int workerThreadCount) {
        this(workerThreadCount, null, null, DEFAULT_PRIORITY_COUNT, null);
    }

    public ExecutorManager(int workerThreadCount, Consumer<Thread> threadInitializer) {
        this(workerThreadCount, threadInitializer, null, DEFAULT_PRIORITY_COUNT, null);
    }

    public ExecutorManager(int workerThreadCount, Consumer<Thread> threadInitializer, int priorityCount) {
        this(workerThreadCount, threadInitializer, null, priorityCount, null);
    }

    public ExecutorManager(int workerThreadCount, Consumer<Thread> threadInitializer,
                           Runnable threadPrologue, int priorityCount) {
        this(workerThreadCount, threadInitializer, threadPrologue, priorityCount, null);
    }

    public ExecutorManager(int workerThreadCount, Consumer<Thread> threadInitializer,
                           Runnable threadPrologue, int priorityCount,
                           Consumer<Thread> urgentThreadInitializer) {
        this.workQueue = new BucketTaskPriorityQueue(priorityCount);
        int workers = Math.max(1, workerThreadCount);
        Consumer<Thread> initializer = threadInitializer != null ? threadInitializer : thread -> {
        };
        Consumer<Thread> urgentInitializer = urgentThreadInitializer != null ? urgentThreadInitializer : initializer;

        this.workerThreads = new WorkerThread[workers];
        for (int i = 0; i < workers; i++) {
            WorkerThread worker = new WorkerThread(this, threadPrologue);
            worker.setName("taskflow-worker-" + i);
            worker.setDaemon(true);
            initializer.accept(worker);
            this.workerThreads[i] = worker;
        }
        this.urgentThread = new UrgentWorkerThread(this);
        this.urgentThread.setName("taskflow-urgent");
        this.urgentThread.setDaemon(true);
        urgentInitializer.accept(this.urgentThread);

        for (WorkerThread worker : this.workerThreads) {
            worker.start();
        }
        this.urgentThread.start();
    }

    /**
     * Queue a task at a priority, move a queued task, or arrange one
     * re-run of a running task. See {@link Task} for the lifecycle.
     */
    public void schedule(Task task, int priority) {
        Objects.requireNonNull(task, "task");
        this.workQueue.checkPriority(priority);
        if (this.shutdown.get()) {
            throw new RejectedExecutionException("ExecutorManager is shut down");
        }
        if (task == Task.TOMBSTONE) {
            return;
        }
        this.workQueue.requeue(task, priority);
        if (task.isQueued()) {
            this.wake(priority);
        }
    }

    /** Queue a plain runnable at a priority, with no lock tokens. */
    public void schedule(Runnable runnable, int priority) {
        this.schedule(new SimpleTask(runnable), priority);
    }

    /** An {@link Executor} view that schedules at a fixed priority. */
    public Executor executor(int priority) {
        this.workQueue.checkPriority(priority);
        return runnable -> this.schedule(runnable, priority);
    }

    /** Same effect as {@link #schedule(Task, int)}. */
    public void changePriority(Task task, int priority) {
        this.schedule(task, priority);
    }

    /**
     * Stop taking new work. Threads exit after their current task;
     * queued tasks are dropped. Idempotent and non-blocking.
     */
    public void shutdown() {
        if (!this.shutdown.compareAndSet(false, true)) {
            return;
        }
        for (WorkerThread worker : this.workerThreads) {
            worker.shutdown();
        }
        this.urgentThread.shutdown();
        this.waitObj.release(this.workerThreads.length * 128);
        this.urgentWakeup.release(128);
    }

    boolean isShutdown() {
        return this.shutdown.get();
    }

    private void wake(int priority) {
        this.waitObj.release();
        if (priority == 0) {
            this.urgentWakeup.release();
        }
    }

    Task doDequeueFIFO() {
        return this.workQueue.dequeue();
    }

    Task doDequeueAtPriority(int priority) {
        return this.workQueue.dequeue(priority);
    }

    private static Set<LockToken> tokensOf(Task task) {
        LockToken[] tokens = task.lockTokens();
        if (tokens == null || tokens.length == 0) {
            return Set.of();
        }
        Set<LockToken> unique = new LinkedHashSet<>();
        for (LockToken token : tokens) {
            if (token != null) {
                unique.add(token);
            }
        }
        return unique;
    }

    /** Claim all of a task's tokens if every one is free or already its own. */
    boolean tryLock(Task task) {
        synchronized (this.lockMonitor) {
            return this.tryLockLocked(task);
        }
    }

    private boolean tryLockLocked(Task task) {
        Set<LockToken> tokens = tokensOf(task);
        for (LockToken token : tokens) {
            Task owner = this.heldTokens.get(token);
            if (owner != null && owner != task) {
                return false;
            }
        }
        for (LockToken token : tokens) {
            this.heldTokens.put(token, task);
        }
        return true;
    }

    /**
     * Release a task's tokens, then reserve tokens for parked waiters
     * whose tokens are now all free (highest priority first; a blocked
     * waiter does not block later non-conflicting ones) and re-queue them.
     */
    void releaseLocks(Task task) {
        List<Task> toWake = new ArrayList<>();
        synchronized (this.lockMonitor) {
            this.heldTokens.values().removeIf(owner -> owner == task);
            if (!this.lockWaiters.isEmpty()) {
                List<Task> waiters = new ArrayList<>(this.lockWaiters);
                waiters.sort((a, b) -> Integer.compare(a.currentPriority(), b.currentPriority()));
                for (Task waiter : waiters) {
                    if (this.tryLockLocked(waiter)) {
                        this.lockWaiters.remove(waiter);
                        toWake.add(waiter);
                    }
                }
            }
        }
        for (Task waiter : toWake) {
            if (!this.shutdown.get()) {
                this.workQueue.enqueueParked(waiter);
                this.wake(Math.max(0, waiter.currentPriority()));
            } else {
                waiter.reset();
            }
        }
    }

    /** Lock, run, propagate any exception, release, and re-queue if pending. */
    void executeTask0(Task task) {
        synchronized (this.lockMonitor) {
            if (!this.tryLockLocked(task)) {
                task.park();
                this.lockWaiters.add(task);
                return;
            }
            this.lockWaiters.remove(task);
        }
        AtomicBoolean released = new AtomicBoolean(false);
        Runnable releaseLocks = () -> {
            if (released.compareAndSet(false, true)) {
                this.releaseLocks(task);
            }
        };
        boolean urgent = task.claimedPriority() == 0;
        if (urgent) {
            this.p0Workers.incrementAndGet();
        }
        try {
            task.run(releaseLocks);
        } catch (Throwable t) {
            try {
                task.propagateException(t);
            } catch (Throwable inner) {
                inner.printStackTrace();
            }
        } finally {
            if (urgent) {
                this.p0Workers.decrementAndGet();
            }
            releaseLocks.run();
            int pending = task.finishRun();
            if (pending >= 0) {
                if (this.shutdown.get()) {
                    task.reset();
                } else {
                    this.workQueue.enqueueParked(task);
                    this.wake(pending);
                }
            }
        }
    }
}
