/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

import java.util.Objects;

/**
 * One submitted draw, before batching.
 *
 * @param id             caller-owned identifier (entity, chunk section, quad
 *                       group, ...); carried through untouched for the sink
 * @param pass           render pass. Contiguous runs of equal
 *                       {@code (pass, transparent)} form a segment; the planner
 *                       never moves an item across a segment boundary, so pass
 *                       ordering chosen by the caller is preserved exactly
 * @param transparent    transparent items are depth-sorted back-to-front and
 *                       are not regrouped by state unless explicitly allowed.
 *                       Labelling an item {@code transparent=false} does NOT
 *                       by itself make it regroupable: see {@code ordered}
 * @param ordered        explicit order-dependence classification. When true
 *                       (and {@code transparent=false}) the planner preserves
 *                       exact submission order: adjacent-only coalescing, no
 *                       regrouping, no depth sort — regardless of blend or
 *                       sort options. Use for coplanar/equal-depth overlap,
 *                       decals, painter-order and GUI-style passes. Even when
 *                       false, the planner treats the item as ordered if its
 *                       state is not {@link RenderState#orderIndependent()}
 *                       (blend on, depth write off, or a depth function other
 *                       than {@code LESS}/{@code LEQUAL}), so a mislabelled
 *                       "opaque" blended item can never be regrouped. For
 *                       transparent items this flag does not disable the
 *                       back-to-front sort; use {@code transparent=false,
 *                       ordered=true} for exact submission order
 * @param depth          view-space distance, larger = farther. Must be finite.
 *                       Only used for ordering inside a segment
 * @param state          pipeline state this draw needs
 * @param topology       primitive topology
 * @param vertexFormatId opaque vertex-format handle; different formats never
 *                       share a batch
 * @param vertexCount    vertices contributed (for caps/statistics), {@code >= 0}
 * @param indexCount     indices contributed, {@code >= 0}
 * @param mergeable      true only if this item's geometry can be concatenated
 *                       with same-key neighbours into a single draw call (no
 *                       per-item uniforms/transforms left un-baked, compatible
 *                       buffer layout). Non-mergeable items still benefit from
 *                       state grouping, they just stay separate draw calls
 */
public record DrawItem(
        long id,
        int pass,
        boolean transparent,
        float depth,
        RenderState state,
        Topology topology,
        int vertexFormatId,
        int vertexCount,
        int indexCount,
        boolean mergeable,
        boolean ordered) {

    public DrawItem {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(topology, "topology");
        if (!Float.isFinite(depth)) throw new IllegalArgumentException("depth not finite: " + depth);
        if (vertexCount < 0) throw new IllegalArgumentException("vertexCount < 0: " + vertexCount);
        if (indexCount < 0) throw new IllegalArgumentException("indexCount < 0: " + indexCount);
    }

    /**
     * True when the planner must preserve this item's submission order
     * relative to its opaque-segment neighbours: explicitly {@code ordered},
     * or carrying a state that is not order-independent. Transparent items
     * are governed by the transparent rules instead and report false here.
     */
    public boolean requiresSubmissionOrder() {
        return !transparent && (ordered || !state.orderIndependent());
    }

    /**
     * Convenience factory for a mergeable opaque triangle item. Regrouping
     * still only happens if {@code state} is order-independent; a blended /
     * depth-write-off / non-{@code LESS,LEQUAL} state is automatically
     * planned order-preserved instead of being regrouped or rejected.
     */
    public static DrawItem opaque(long id, int pass, float depth, RenderState state,
                                  int vertexFormatId, int vertexCount) {
        return new DrawItem(id, pass, false, depth, state,
                Topology.TRIANGLES, vertexFormatId, vertexCount, vertexCount, true, false);
    }

    /**
     * Convenience factory for a mergeable ordered (non-transparent) triangle
     * item: exact submission order, adjacent-only coalescing, no depth sort.
     * The escape hatch for legitimate ordered passes and coplanar overlap.
     */
    public static DrawItem ordered(long id, int pass, float depth, RenderState state,
                                   int vertexFormatId, int vertexCount) {
        return new DrawItem(id, pass, false, depth, state,
                Topology.TRIANGLES, vertexFormatId, vertexCount, vertexCount, true, true);
    }

    /** Convenience factory for a mergeable transparent triangle item. */
    public static DrawItem transparent(long id, int pass, float depth, RenderState state,
                                       int vertexFormatId, int vertexCount) {
        return new DrawItem(id, pass, true, depth, state,
                Topology.TRIANGLES, vertexFormatId, vertexCount, vertexCount, true, false);
    }
}
