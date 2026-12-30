package com.arzh.vexor.workload;

/**
 * Scheduling priority for shared background work. Lower ordinal runs first;
 * tasks of equal priority run in submission order (FIFO).
 *
 * <ul>
 *   <li>{@link #HIGH} - latency-sensitive work a player can feel
 *       (e.g. preparing data the render/tick thread is about to need).</li>
 *   <li>{@link #NORMAL} - ordinary background work. The default.</li>
 *   <li>{@link #LOW} - useful but never urgent (cache warming, stats).</li>
 *   <li>{@link #DEFERRED} - only when nothing else is queued, and pausable
 *       wholesale via {@link TaskScheduler#setDeferredEnabled(boolean)}
 *       under memory/CPU pressure. May starve while higher work keeps
 *       arriving; that is by design, so never put progress-critical work
 *       here.</li>
 * </ul>
 */
public enum TaskPriority {
    HIGH,
    NORMAL,
    LOW,
    DEFERRED
}
