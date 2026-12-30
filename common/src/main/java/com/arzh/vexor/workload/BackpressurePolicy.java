package com.arzh.vexor.workload;

/** What {@link TaskScheduler} does when its bounded queue is full. */
public enum BackpressurePolicy {
    /**
     * Refuse the incoming task. Its handle is returned already in
     * {@link TaskState#REJECTED}; nothing throws into the caller.
     */
    REJECT,
    /**
     * Evict the lowest-priority queued task (newest first within that
     * priority) if the incoming task outranks it; the evicted handle ends
     * {@link TaskState#DROPPED}. If the incoming task does not outrank
     * anything queued, it is rejected instead.
     */
    DROP_LOWEST_PRIORITY,
    /**
     * Run the task synchronously on the submitting thread. Only safe for
     * short tasks submitted off the render/tick thread; a slow task here
     * stalls whoever submitted it.
     */
    CALLER_RUNS
}
