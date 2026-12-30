package com.arzh.vexor.workload;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Handle for one submitted task: inspect it, cancel it, or wait for it.
 * Doubles as the scheduler's queue node; the package-private fields are
 * scheduler bookkeeping, not API.
 */
public final class TaskHandle<T> {
    private final long id;
    private final String name;
    private final TaskPriority priority;
    private final AtomicReference<TaskState> state = new AtomicReference<>(TaskState.QUEUED);
    private final CountDownLatch done = new CountDownLatch(1);

    // Scheduler bookkeeping (guarded by the scheduler lock unless volatile).
    final Callable<T> work;
    final long sequence;
    final long submitNanos;
    final long notBeforeNanos;
    volatile Thread runner;
    volatile boolean cancelRequested;
    TaskScheduler owner;

    private volatile T result;
    private volatile Throwable failure;

    TaskHandle(long id, String name, TaskPriority priority, Callable<T> work,
               long sequence, long notBeforeNanos) {
        this.id = id;
        this.name = name;
        this.priority = priority;
        this.work = work;
        this.sequence = sequence;
        this.submitNanos = System.nanoTime();
        this.notBeforeNanos = notBeforeNanos;
    }

    public long id() { return id; }

    public String name() { return name; }

    public TaskPriority priority() { return priority; }

    public TaskState state() { return state.get(); }

    public boolean isDone() { return state.get().isDone(); }

    /** Result of a {@link TaskState#COMPLETED} task, otherwise null. */
    public T result() { return result; }

    /** Failure of a {@link TaskState#FAILED} task, otherwise null. */
    public Throwable failure() { return failure; }

    /**
     * Cancels this task. A queued task is removed and never runs. A running
     * task is only interrupted when {@code mayInterrupt} is true, and even
     * then it ends {@link TaskState#CANCELLED} only if it actually stops
     * (throws / returns after noticing the interrupt); a task that ignores
     * interruption and returns normally still completes.
     *
     * @return true if this call moved the task toward cancellation
     */
    public boolean cancel(boolean mayInterrupt) {
        TaskScheduler scheduler = owner;
        if (scheduler != null) return scheduler.cancel(this, mayInterrupt);
        return transition(TaskState.QUEUED, TaskState.CANCELLED);
    }

    /** Waits up to {@code timeout} for a terminal state. */
    public boolean await(long timeout, TimeUnit unit) throws InterruptedException {
        return done.await(timeout, unit);
    }

    // ---- scheduler-side transitions -------------------------------------

    boolean transition(TaskState from, TaskState to) {
        if (state.compareAndSet(from, to)) {
            if (to.isDone()) done.countDown();
            return true;
        }
        return false;
    }

    void finish(TaskState terminal, T value, Throwable error) {
        result = value;
        failure = error;
        state.set(terminal);
        done.countDown();
    }

    @Override
    public String toString() {
        return "Task#" + id + "[" + name + ", " + priority + ", " + state.get() + "]";
    }
}
