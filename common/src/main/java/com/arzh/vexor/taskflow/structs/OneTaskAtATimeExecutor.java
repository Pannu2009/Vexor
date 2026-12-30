package com.arzh.vexor.taskflow.structs;

import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Serializes commands onto a backing executor: commands run one at a
 * time, in submission order, never concurrently with each other.
 */
public class OneTaskAtATimeExecutor implements Executor {

    private final Queue<Runnable> queue;
    private final Executor backingExecutor;
    private final AtomicBoolean drainScheduled = new AtomicBoolean(false);

    public OneTaskAtATimeExecutor(Queue<Runnable> queue, Executor backingExecutor) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.backingExecutor = Objects.requireNonNull(backingExecutor, "backingExecutor");
    }

    @Override
    public void execute(Runnable command) {
        this.queue.add(Objects.requireNonNull(command, "command"));
        this.kick();
    }

    private void kick() {
        if (!this.drainScheduled.compareAndSet(false, true)) {
            return;
        }
        try {
            this.backingExecutor.execute(this::drain);
        } catch (RejectedExecutionException rejected) {
            // Never lose queued work because the backing pool is full or
            // stopping: drain on the submitting thread instead.
            this.drain();
        }
    }

    private void drain() {
        try {
            Runnable command;
            while ((command = this.queue.poll()) != null) {
                try {
                    command.run();
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        } finally {
            this.drainScheduled.set(false);
            // A command may have arrived between the last poll and
            // clearing the flag; if so, schedule another drain.
            if (!this.queue.isEmpty()) {
                this.kick();
            }
        }
    }
}
