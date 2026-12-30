package com.arzh.vexor.taskflow.executor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * FIFO buckets, one per priority. Priority 0 is the most urgent and is
 * drained first; within a bucket tasks come out in arrival order.
 *
 * <p>Reprioritizing a queued task adds a fresh entry at the new priority
 * and leaves the old entry stale; stale entries are skipped when reached.
 * {@link #size()} counts entries still in the buckets, so it may briefly
 * include a stale entry that has not been skipped yet.
 */
public class BucketTaskPriorityQueue {

    private final Deque<Task>[] buckets;
    private int entryCount;

    @SuppressWarnings("unchecked")
    public BucketTaskPriorityQueue(int priorityCount) {
        if (priorityCount <= 0) {
            throw new IllegalArgumentException("priorityCount must be positive: " + priorityCount);
        }
        this.buckets = new Deque[priorityCount];
        for (int i = 0; i < priorityCount; i++) {
            this.buckets[i] = new ArrayDeque<>();
        }
    }

    int priorityCount() {
        return this.buckets.length;
    }

    void checkPriority(int priority) {
        if (priority < 0 || priority >= this.buckets.length) {
            throw new IllegalArgumentException(
                    "priority " + priority + " outside [0, " + this.buckets.length + ")");
        }
    }

    /**
     * Enqueue a task, or move an already queued task to a new priority.
     * Scheduling a running task records a pending re-run instead and adds
     * no entry.
     *
     * @return true iff the task was not already queued.
     */
    public boolean requeue(Task task, int priority) {
        Objects.requireNonNull(task, "task");
        this.checkPriority(priority);
        boolean newlyQueued = task.offer(priority);
        if (task.isQueued()) {
            synchronized (this) {
                this.buckets[priority].offerLast(task);
                this.entryCount++;
            }
        }
        return newlyQueued;
    }

    /**
     * Add a bucket entry for a task that is already in the queued state
     * but currently has no entry (it was parked waiting for locks, or a
     * pending re-run just became due).
     */
    void enqueueParked(Task task) {
        int priority = task.currentPriority();
        if (priority < 0) {
            return;
        }
        synchronized (this) {
            this.buckets[priority].offerLast(task);
            this.entryCount++;
        }
    }

    /**
     * Remove and return the longest-waiting live task from the most
     * urgent non-empty bucket, or {@code null} if there is none. The
     * returned task is claimed and will not be returned again for the
     * same queueing.
     */
    public Task dequeue() {
        synchronized (this) {
            for (int priority = 0; priority < this.buckets.length; priority++) {
                Task task = this.dequeueLocked(priority);
                if (task != null) {
                    return task;
                }
            }
            return null;
        }
    }

    /** Like {@link #dequeue()} but restricted to one bucket. */
    Task dequeue(int priority) {
        this.checkPriority(priority);
        synchronized (this) {
            return this.dequeueLocked(priority);
        }
    }

    private Task dequeueLocked(int priority) {
        Deque<Task> bucket = this.buckets[priority];
        Task entry;
        while ((entry = bucket.pollFirst()) != null) {
            this.entryCount--;
            if (entry.pollAtPriority(priority)) {
                return entry;
            }
            // Stale entry: the task moved, was claimed through another
            // entry, or finished. Skip it and keep looking.
        }
        return null;
    }

    /** Entries currently in the buckets, stale ones not yet skipped included. */
    public synchronized int size() {
        return this.entryCount;
    }
}
