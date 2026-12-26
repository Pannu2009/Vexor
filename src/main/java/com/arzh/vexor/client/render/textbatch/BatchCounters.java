package com.arzh.vexor.client.render.textbatch;

import java.util.EnumMap;
import java.util.Map;

/** Plain diagnostics counters for text batching. Render-thread only. */
public final class BatchCounters {

    /** Immutable point-in-time copy of the counters. */
    public record BatchSnapshot(
            long submitted,
            long batchedQuads,
            long flushedRuns,
            Map<FlushReason, Long> flushesByReason,
            long immediateQuads,
            long droppedQuads,
            long gateTrips) {
    }

    private long submitted;
    private long batchedQuads;
    private long flushedRuns;
    private final EnumMap<FlushReason, Long> flushesByReason = new EnumMap<>(FlushReason.class);
    private long immediateQuads;
    private long droppedQuads;
    private long gateTrips;

    void countSubmitted() {
        submitted++;
    }

    void countBatchedRun(int quadCount, FlushReason reason) {
        batchedQuads += quadCount;
        flushedRuns++;
        flushesByReason.merge(reason, 1L, Long::sum);
    }

    void countImmediate() {
        immediateQuads++;
    }

    void countDropped() {
        droppedQuads++;
    }

    void countGateTrip() {
        gateTrips++;
    }

    public BatchSnapshot snapshot() {
        return new BatchSnapshot(submitted, batchedQuads, flushedRuns,
                Map.copyOf(flushesByReason), immediateQuads, droppedQuads, gateTrips);
    }
}
