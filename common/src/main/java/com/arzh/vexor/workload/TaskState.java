package com.arzh.vexor.workload;

/** Lifecycle state of a task submitted to {@link TaskScheduler}. */
public enum TaskState {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    /** Cancelled before it ran, or interrupted while running. */
    CANCELLED,
    /** Refused at submit time: queue full, or scheduler shut down. */
    REJECTED,
    /** Evicted from a full queue by a higher-priority task. */
    DROPPED;

    public boolean isDone() {
        return this == COMPLETED || this == FAILED || this == CANCELLED
                || this == REJECTED || this == DROPPED;
    }
}
