package com.arzh.vexor.chroniccore;

/**
 * Implemented by any module that owns a shrinkable cache (MemoryFix,
 * ChronicCache, ChronicStore, texture/model caches, GPU arena...).
 * ChronicBrain coordinates through this interface only; it never
 * reaches into a module's internals. A module that does not implement
 * it is simply skipped.
 *
 * <p>Thread-affinity: calls arrive on the ChronicBrain sampler thread.
 * Implementations must not block it and must not touch render/server
 * thread state directly — hand the work to the owning module's queue.
 * Every call must be reversible and idempotent: trimming to the same
 * fraction twice, or trimming back to 1.0, is always safe. Gameplay
 * state must never be discarded through this interface; caches only.
 */
public interface MemoryTrimmer {

    /** Short module name for log lines, e.g. "MemoryFix". */
    default String name() {
        return getClass().getSimpleName();
    }

    /**
     * Shrink soft caches toward {@code fraction} of their normal size
     * (0.75 = keep three quarters, 1.0 = back to normal). Values are
     * clamped to 0..1 by the caller.
     */
    void trimToFraction(double fraction);

    /** Drop every soft cache entry. EMERGENCY only. */
    void clearSoftCaches();

    /** Approximate bytes currently held, or -1 if not tracked. */
    default long estimatedBytes() {
        return -1L;
    }
}
