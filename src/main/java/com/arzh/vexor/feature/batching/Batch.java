/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

import java.util.List;
import java.util.Objects;

/**
 * A run of items sharing one pipeline state, topology and vertex format.
 * Immutable; {@link #items()} is unmodifiable and in final draw order.
 */
public record Batch(
        int pass,
        boolean transparent,
        RenderState state,
        Topology topology,
        int vertexFormatId,
        boolean mergeable,
        List<DrawItem> items,
        long totalVertices,
        long totalIndices) {

    public Batch {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(topology, "topology");
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        if (items.isEmpty()) throw new IllegalArgumentException("batch must not be empty");
        if (totalVertices < 0 || totalIndices < 0) {
            throw new IllegalArgumentException("negative totals");
        }
    }

    /** Build a batch from same-key items, computing totals. */
    static Batch of(List<DrawItem> items) {
        DrawItem first = items.get(0);
        long v = 0;
        long i = 0;
        for (DrawItem item : items) {
            v += item.vertexCount();
            i += item.indexCount();
        }
        return new Batch(first.pass(), first.transparent(), first.state(),
                first.topology(), first.vertexFormatId(), first.mergeable(),
                items, v, i);
    }

    /**
     * Draw calls this batch costs: 1 if mergeable (geometry concatenated),
     * otherwise one per item (state is still applied only once).
     */
    public int drawCallCount() {
        return mergeable ? 1 : items.size();
    }
}
