/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.worldgen;

import java.util.Objects;

/**
 * One unit of chunk-generation work.
 *
 * @param key           chunk identity; also the deduplication key
 * @param priority      base priority before aging
 * @param estimatedCost abstract budget units (not wall-clock time); at least 1
 * @param enqueuedTick  caller-supplied tick at offer time; drives aging
 * @param action        work to run after the task is drained, or {@code null}
 *                      when the caller dispatches by key itself. The queue
 *                      never runs this action.
 */
public record WorldgenTask(
        ChunkKey key,
        TaskPriority priority,
        int estimatedCost,
        long enqueuedTick,
        Runnable action) {

    public WorldgenTask {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(priority, "priority");
        if (estimatedCost < 1) {
            throw new IllegalArgumentException("estimatedCost must be >= 1: " + estimatedCost);
        }
    }

    public WorldgenTask(ChunkKey key, TaskPriority priority, int estimatedCost, long enqueuedTick) {
        this(key, priority, estimatedCost, enqueuedTick, null);
    }
}
