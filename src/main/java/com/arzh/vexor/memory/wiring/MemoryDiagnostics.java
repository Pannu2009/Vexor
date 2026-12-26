package com.arzh.vexor.memory.wiring;

import java.util.List;

/**
 * One snapshot of every pool's size/counters for the perf overlay or a
 * throttled log line. Pure data; rendering is the caller's job.
 *
 * <p>Honesty labels: hit/miss/eviction counts and entry counts are exact.
 * {@code derivedCacheBytes} is exact only with respect to the caller's
 * weigher. {@code estimatedBytesSaved} multiplies intern hits by a
 * caller-supplied unit size and is an estimate, never a measurement —
 * real saving needs a heap measurement in game, which has not run.
 */
public record MemoryDiagnostics(
        boolean masterEnabled,
        PoolLine paint,
        PoolLine cell,
        PoolLine payload,
        PoolLine derivedCache,
        long derivedCacheBytes,
        long estimatedBytesSaved) {

    public record PoolLine(String name, boolean active, boolean tripped,
                           int size, long hits, long misses,
                           long evictionsOrRefusals, long failures) {
        public double hitRate() {
            long total = hits + misses;
            return total == 0 ? 0.0 : (double) hits / total;
        }
    }

    /** Short lines for overlay/log; estimates are labelled as estimates. */
    public List<String> renderLines() {
        return List.of(
                "memory pools master=" + (masterEnabled ? "on" : "off"),
                line(paint), line(cell), line(payload), line(derivedCache),
                "derived cache bytes (weigher units)=" + derivedCacheBytes,
                "estimated bytes saved by interning (estimate, not measured)="
                        + estimatedBytesSaved);
    }

    private static String line(PoolLine p) {
        return p.name() + " active=" + p.active() + " tripped=" + p.tripped()
                + " size=" + p.size() + " hits=" + p.hits() + " misses=" + p.misses()
                + " hitRate=" + String.format("%.3f", p.hitRate())
                + " evict/refuse=" + p.evictionsOrRefusals()
                + " failures=" + p.failures();
    }
}
