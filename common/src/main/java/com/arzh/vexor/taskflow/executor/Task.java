package com.arzh.vexor.taskflow.executor;

/**
 * A unit of work for {@link ExecutorManager}.
 *
 * <p>Lifecycle: idle, queued at a priority, claimed (dequeued and either
 * acquiring locks or running), or running with one pending re-run queued
 * behind it. Scheduling an idle task queues it, scheduling a queued task
 * moves it, and scheduling a running task arranges exactly one more run
 * after the current one. A task instance belongs to one manager at a
 * time.
 */
public abstract class Task {

    /** Priority value meaning "not queued". */
    public static final int P_REMOVED = -1;

    private static final int CLAIMED = -2;

    // Guarded by this. Either P_REMOVED, CLAIMED, or a queued priority
    // (>= 0). pendingPriority is the priority of the re-run requested
    // while claimed, or P_REMOVED when there is none.
    private int state = P_REMOVED;
    private int pendingPriority = P_REMOVED;
    private int claimedPriority = P_REMOVED;

    /**
     * Do the work. {@code releaseLocks} releases this task's lock tokens
     * early; it is idempotent, and the manager releases any tokens still
     * held once this method returns or throws.
     */
    public abstract void run(Runnable releaseLocks);

    /** Called by the manager when {@link #run} throws. */
    public abstract void propagateException(Throwable t);

    /**
     * Tokens that must all be free before {@link #run} starts. Returning
     * {@code null} means no locks. The array must not be mutated while
     * the task is queued or running.
     */
    public abstract LockToken[] lockTokens();

    /**
     * Offer this task to a queue at the given priority.
     *
     * @return true if the task became newly queued and needs a queue
     *         entry plus a worker wakeup; false if it was already queued
     *         (priority updated in place, but the caller should still add
     *         an entry at the new priority so the move takes effect) or
     *         if a pending re-run was recorded behind a running task.
     */
    synchronized boolean offer(int priority) {
        if (this.state == P_REMOVED) {
            this.state = priority;
            return true;
        }
        if (this.state == CLAIMED) {
            this.pendingPriority = priority;
            return false;
        }
        this.state = priority;
        return false;
    }

    /** Whether the task is currently queued (not idle, not claimed). */
    synchronized boolean isQueued() {
        return this.state >= 0;
    }

    /** Current queued or pending priority, or {@link #P_REMOVED}. */
    synchronized int currentPriority() {
        if (this.state >= 0) {
            return this.state;
        }
        return this.pendingPriority;
    }

    /**
     * Claim a queued task iff it is still queued at exactly this
     * priority. Stale queue entries left by reprioritization fail here.
     */
    boolean pollAtPriority(int priority) {
        synchronized (this) {
            if (this.state != priority) {
                return false;
            }
            this.state = CLAIMED;
            this.claimedPriority = priority;
            return true;
        }
    }

    /**
     * Update the priority of a queued task or of a pending re-run.
     *
     * @return true if a queued/pending priority was updated.
     */
    boolean changePriority(int newPriority) {
        synchronized (this) {
            if (this.state >= 0) {
                this.state = newPriority;
                return true;
            }
            if (this.state == CLAIMED && this.pendingPriority >= 0) {
                this.pendingPriority = newPriority;
                return true;
            }
            return false;
        }
    }

    /** Priority this task was claimed at, for the current claim. */
    synchronized int claimedPriority() {
        return this.claimedPriority;
    }

    /** Put a claimed task back to queued (it is waiting for locks). */
    synchronized void park() {
        if (this.state == CLAIMED) {
            // A re-run requested while claimed folds into the parked
            // queueing: the task has not run yet for this queueing.
            this.state = this.pendingPriority >= 0 ? this.pendingPriority : this.claimedPriority;
            this.pendingPriority = P_REMOVED;
        }
    }

    /**
     * Finish a claimed run.
     *
     * @return the pending re-run priority to re-queue at, or
     *         {@link #P_REMOVED} if the task is now idle.
     */
    synchronized int finishRun() {
        int pending = this.pendingPriority;
        this.pendingPriority = P_REMOVED;
        if (pending >= 0) {
            this.state = pending;
        } else {
            this.state = P_REMOVED;
        }
        return pending;
    }

    /** Return the task to idle, dropping any pending re-run. */
    void reset() {
        synchronized (this) {
            this.state = P_REMOVED;
            this.pendingPriority = P_REMOVED;
        }
    }

    /** Shared no-op task that is never queued or run. */
    public static final Task TOMBSTONE = new Task() {
        @Override
        public void run(Runnable releaseLocks) {
        }

        @Override
        public void propagateException(Throwable t) {
        }

        @Override
        public LockToken[] lockTokens() {
            return new LockToken[0];
        }

        @Override
        synchronized boolean offer(int priority) {
            return false;
        }

        @Override
        boolean pollAtPriority(int priority) {
            return false;
        }

        @Override
        boolean changePriority(int newPriority) {
            return false;
        }

        @Override
        void reset() {
        }
    };
}
