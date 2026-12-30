package com.arzh.vexor.taskflow.scheduler;

import com.arzh.vexor.taskflow.util.Assertions;

import java.util.Objects;

/**
 * One-shot cancellation handle for an in-flight transaction. Exactly one
 * of {@link #cancel()} and {@link #complete()} wins; the loser learns so
 * from the {@code false} return and must abandon its result.
 */
public class Cancellable {

    private enum State {PENDING, CANCELLED, COMPLETED}

    private State state = State.PENDING;
    private Runnable onCancel;

    /**
     * Register the cancellation hook. If already cancelled, the hook runs
     * immediately; registering after completion is an error. Registering
     * again while pending replaces the previous hook.
     */
    public void setup(Runnable onCancel) {
        Objects.requireNonNull(onCancel, "onCancel");
        boolean runNow;
        synchronized (this) {
            Assertions.assertTrue(this.state != State.COMPLETED,
                    "Cancellation is already completed when setup");
            runNow = this.state == State.CANCELLED;
            if (!runNow) {
                this.onCancel = onCancel;
            }
        }
        if (runNow) {
            onCancel.run();
        }
    }

    /** Mark the transaction completed. Returns false if it was cancelled. */
    public boolean complete() {
        synchronized (this) {
            if (this.state != State.PENDING) {
                return false;
            }
            this.state = State.COMPLETED;
            this.onCancel = null;
            return true;
        }
    }

    /** Cancel the transaction, running the hook once if one was set. */
    public boolean cancel() {
        Runnable hook;
        synchronized (this) {
            if (this.state != State.PENDING) {
                return false;
            }
            this.state = State.CANCELLED;
            hook = this.onCancel;
            this.onCancel = null;
        }
        if (hook != null) {
            hook.run();
        }
        return true;
    }

    public synchronized boolean isCancelled() {
        return this.state == State.CANCELLED;
    }

    public synchronized boolean isCompleted() {
        return this.state == State.COMPLETED;
    }
}
