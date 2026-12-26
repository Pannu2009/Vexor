package com.arzh.vexor.feature.culling;

/**
 * Pure per-window occlusion-probe budget with rotating priority, so the
 * same first entities in render order cannot starve every other entity
 * forever (the old budget admitted the first N callers each window; the
 * rest failed open every frame and were never occlusion-checked).
 *
 * <p>Each entity id belongs to one of {@link #SLOTS} slots. In each window
 * one slot has priority and may use the whole budget; other slots together
 * may use at most half, reserving the rest for the priority slot. The
 * priority slot rotates every window, so every entity gets a priority
 * window every {@code SLOTS} windows. Denied entities fail open (render),
 * never stale-hidden. No allocation, no clock: callers pass nanos.
 */
public final class OcclusionBudget {
    public static final int SLOTS = 16;

    private final int capPerWindow;
    private final long windowNanos;
    private long windowStartNanos;
    private boolean started;
    private long windowIndex;
    private int usedThisWindow;
    private int usedByNonPriority;

    public OcclusionBudget(int capPerWindow, long windowNanos) {
        this.capPerWindow = Math.max(1, capPerWindow);
        this.windowNanos = Math.max(1L, windowNanos);
    }

    /** Slot for an entity id; stable for the entity's lifetime. */
    public static int slotFor(int entityId) {
        return Math.floorMod(entityId, SLOTS);
    }

    public int prioritySlot() {
        return (int) Math.floorMod(windowIndex, SLOTS);
    }

    /**
     * Try to spend one probe for this entity in the current window.
     * @return true if admitted; false means fail open this frame
     */
    public boolean tryAcquire(int entityId, long nowNanos) {
        if (!started) {
            started = true;
            windowStartNanos = nowNanos;
        }
        if (nowNanos - windowStartNanos >= windowNanos) {
            // Advance by whole windows so priority keeps rotating even
            // after a long frame gap instead of restarting at slot 0.
            long elapsedWindows = (nowNanos - windowStartNanos) / windowNanos;
            windowIndex += Math.max(1L, elapsedWindows);
            windowStartNanos = nowNanos;
            usedThisWindow = 0;
            usedByNonPriority = 0;
        }
        if (usedThisWindow >= capPerWindow) return false;
        boolean priority = slotFor(entityId) == prioritySlot();
        if (!priority && usedByNonPriority >= capPerWindow / 2) return false;
        usedThisWindow++;
        if (!priority) usedByNonPriority++;
        return true;
    }

    public int usedThisWindow() {
        return usedThisWindow;
    }

    public int capPerWindow() {
        return capPerWindow;
    }

    /** Monotonic window counter; lets callers align companion budgets. */
    public long windowIndex() {
        return windowIndex;
    }

    public long windowNanos() {
        return windowNanos;
    }
}
