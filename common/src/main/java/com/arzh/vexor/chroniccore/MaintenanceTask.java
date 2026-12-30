package com.arzh.vexor.chroniccore;

/**
 * Bounded housekeeping ChronicBrain may run while the host is idle and
 * pressure is calm (purge expired cache entries, enforce the disk
 * cache limit, request a deletion drain...). Maintenance is optional
 * work: it never runs under pressure, never blocks gameplay, and must
 * respect the slice budget it is handed.
 *
 * <p>Thread-affinity: {@link #runSlice(long)} is called on the
 * ChronicBrain sampler thread. A task that does I/O or touches
 * owner-thread state must hand the real work to its own executor /
 * owner thread and return immediately; the slice budget is then the
 * hand-off cost, not the work itself. A throwing task is isolated by
 * the brain and never takes the sampler down.
 */
public interface MaintenanceTask {

    /** Short module name for log lines, e.g. "ChronicDisk". */
    default String name() {
        return getClass().getSimpleName();
    }

    /**
     * Run at most {@code budgetMs} of housekeeping. Interruptible and
     * resumable: whatever does not fit waits for the next idle slice.
     */
    void runSlice(long budgetMs);
}
