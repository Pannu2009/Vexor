package com.arzh.vexor.chroniccore;

/**
 * Implemented by culling/host glue (CullForge, ChronicTick, NeoForge
 * host). Lets ChronicBrain temporarily lower entity/render distance
 * in steps under memory pressure.
 *
 * <p>Caps are in-memory only and lift on recovery or shutdown; saved
 * user settings are never rewritten. One step is one notch below the
 * user's own setting, whatever the host defines a notch as — the host
 * also owns the floor, so the immediate area around the player is
 * never capped away.
 *
 * <p>Thread-affinity: calls arrive on the ChronicBrain sampler thread
 * and must be non-blocking hand-offs to the owning thread.
 */
public interface DistanceCap {

    /** Cap entity render/tick distance {@code steps} notches down. */
    void capEntityDistance(int steps);

    /** Cap render distance {@code steps} notches down. */
    void capRenderDistance(int steps);

    /** Lift every cap back to the user's own settings. */
    void clearCaps();

    /**
     * Fraction of the optional/extra rendering budget allowed
     * (0..1, 1 = untouched) under GPU/frame pressure. Optional
     * rendering only: the player's own graphics settings are never
     * rewritten. Default no-op; sampler-thread call, so hand off
     * through a volatile the render thread reads.
     */
    default void setExtraRenderBudgetFraction(double fraction) {
    }
}
