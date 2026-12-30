package com.arzh.vexor.workload;

import java.util.EnumMap;
import java.util.Map;

/**
 * Point-in-time snapshot of {@link TaskScheduler} counters. Counters are
 * cumulative since the scheduler started; {@code queued}/{@code running}
 * are instantaneous.
 */
public record SchedulerMetrics(
        long submitted,
        long completed,
        long failed,
        long cancelled,
        long rejected,
        long dropped,
        int queued,
        int running,
        int workerCount,
        int queueCapacity,
        boolean deferredEnabled,
        boolean shutdown,
        long totalRunNanos,
        long totalWaitNanos,
        Map<TaskPriority, Integer> queuedByPriority) {

    public SchedulerMetrics {
        EnumMap<TaskPriority, Integer> copy = new EnumMap<>(TaskPriority.class);
        for (TaskPriority p : TaskPriority.values()) copy.put(p, 0);
        if (queuedByPriority != null) copy.putAll(queuedByPriority);
        queuedByPriority = Map.copyOf(copy);
    }

    /** Mean wall time a finished task spent executing, or 0 if none ran. */
    public double averageRunMillis() {
        long ran = completed + failed;
        return ran == 0 ? 0.0 : (totalRunNanos / 1_000_000.0) / ran;
    }

    /** Mean time a started task spent waiting in the queue. */
    public double averageWaitMillis() {
        long started = completed + failed;
        return started == 0 ? 0.0 : (totalWaitNanos / 1_000_000.0) / started;
    }

    public int queued(TaskPriority priority) {
        return queuedByPriority.getOrDefault(priority, 0);
    }
}
