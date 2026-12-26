/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

/**
 * Accounting for one plan, so savings are measurable instead of assumed.
 *
 * @param inputItems            items submitted
 * @param batches               batches produced
 * @param estimatedDrawCalls    sum of {@link Batch#drawCallCount()}
 * @param stateTransitions      batch boundaries where the state actually changes
 *                              (plus the initial apply from unknown state)
 * @param naiveStateFieldSets   field sets if every item applied all
 *                              {@link RenderState#FIELD_COUNT} fields blindly
 * @param plannedStateFieldSets field sets the plan needs when executed through
 *                              a {@link StateTracker} starting from unknown state
 * @param totalVertices         summed vertex counts
 * @param totalIndices          summed index counts
 */
public record PlanStats(
        int inputItems,
        int batches,
        int estimatedDrawCalls,
        int stateTransitions,
        long naiveStateFieldSets,
        long plannedStateFieldSets,
        long totalVertices,
        long totalIndices) {

    /** Field sets avoided versus blind per-item application. Never negative. */
    public long stateFieldSetsSaved() {
        return Math.max(0, naiveStateFieldSets - plannedStateFieldSets);
    }

    /** Draw calls avoided versus one draw per item. Never negative. */
    public int drawCallsSaved() {
        return Math.max(0, inputItems - estimatedDrawCalls);
    }
}
