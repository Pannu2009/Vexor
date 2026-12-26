/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

/**
 * Result of evaluating one subject for one tick/frame.
 *
 * @param band            band the subject was placed in (NEAR when scaling is off/overridden)
 * @param tickThisTick    whether the subject's scaled work should run this tick
 * @param tickInterval    1 = every tick; N = every Nth tick (staggered by subject id)
 * @param renderTier      rendering budget for this frame
 * @param scaled          true if scaling actually reduced work vs. vanilla full rate
 */
public record Decision(
        DistanceBand band,
        boolean tickThisTick,
        int tickInterval,
        RenderTier renderTier,
        boolean scaled) {

    /** Vanilla behaviour: tick now, render fully. */
    public static Decision fullRate() {
        return new Decision(DistanceBand.NEAR, true, 1, RenderTier.FULL, false);
    }
}
