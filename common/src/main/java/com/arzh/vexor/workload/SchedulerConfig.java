package com.arzh.vexor.workload;

import java.util.Objects;

/**
 * Sizing for a {@link TaskScheduler}. The queue is always bounded: an
 * unbounded queue on a low-memory machine just trades a visible rejection
 * for an invisible out-of-memory.
 */
public record SchedulerConfig(int workerCount, int queueCapacity,
                              BackpressurePolicy backpressure,
                              String threadNamePrefix) {

    public SchedulerConfig {
        if (workerCount < 1) throw new IllegalArgumentException("workerCount < 1");
        if (queueCapacity < 1) throw new IllegalArgumentException("queueCapacity < 1");
        Objects.requireNonNull(backpressure, "backpressure");
        if (threadNamePrefix == null || threadNamePrefix.isBlank()) {
            threadNamePrefix = "vexor-work";
        }
    }

    /**
     * Defaults sized for a low-end laptop: leave at least one core for the
     * game, cap at 4 workers, 512 queued tasks, reject on overflow.
     */
    public static SchedulerConfig defaults() {
        int cores = Runtime.getRuntime().availableProcessors();
        int workers = Math.max(2, Math.min(4, cores - 1));
        return new SchedulerConfig(workers, 512, BackpressurePolicy.REJECT, "vexor-work");
    }

    public SchedulerConfig withWorkers(int workers) {
        return new SchedulerConfig(workers, queueCapacity, backpressure, threadNamePrefix);
    }

    public SchedulerConfig withQueueCapacity(int capacity) {
        return new SchedulerConfig(workerCount, capacity, backpressure, threadNamePrefix);
    }

    public SchedulerConfig withBackpressure(BackpressurePolicy policy) {
        return new SchedulerConfig(workerCount, queueCapacity, policy, threadNamePrefix);
    }
}
