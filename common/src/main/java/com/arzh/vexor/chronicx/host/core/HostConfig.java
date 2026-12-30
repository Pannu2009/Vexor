package com.arzh.vexor.chronicx.host.core;

/**
 * Validated host configuration (spec section 9). The NeoForge adapter
 * reads raw values from a ModConfigSpec and passes them through
 * {@link #validated} so a corrupt or hand-edited config clamps to safe
 * values instead of crashing or enabling suppression by accident.
 *
 * <p>Defaults are deliberately conservative: OBSERVE mode, suppression
 * requires full visible coverage sustained over several frames.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec section 9.
 * Clean-room: spec only.
 */
public record HostConfig(
        HostMode mode,
        int workerThreads,
        boolean occlusionCulling,
        double uploadBudgetMillis,
        long uploadBudgetBytes,
        double snapshotBudgetMillis,
        int maxQueuedMeshRequests,
        double suppressMinCoverage,
        int suppressStableFrames,
        boolean debugOverlay) {

    public static HostConfig defaults() {
        return new HostConfig(
                HostMode.OFF,
                0,                 // 0 = auto from CPU count (spec 9)
                true,
                2.0,
                8L * 1024 * 1024,
                1.0,
                256,
                1.0,
                3,
                false);
    }

    /** Clamp every field into its documented range; never throws. */
    public static HostConfig validated(HostMode mode, int workerThreads,
                                       boolean occlusionCulling,
                                       double uploadBudgetMillis, long uploadBudgetBytes,
                                       double snapshotBudgetMillis, int maxQueuedMeshRequests,
                                       double suppressMinCoverage, int suppressStableFrames,
                                       boolean debugOverlay) {
        return new HostConfig(
                mode == null ? HostMode.OFF : mode,
                clamp(workerThreads, 0, 64),
                occlusionCulling,
                clamp(uploadBudgetMillis, 0.1, 16.0),
                clamp(uploadBudgetBytes, 64L * 1024, 256L * 1024 * 1024),
                clamp(snapshotBudgetMillis, 0.1, 8.0),
                clamp(maxQueuedMeshRequests, 64, 65536),
                clamp(suppressMinCoverage, 0.5, 1.0),
                clamp(suppressStableFrames, 1, 600),
                debugOverlay);
    }

    /** Worker count actually used: auto = processors-1, capped, at least 1. */
    public int resolvedWorkerThreads(int availableProcessors) {
        if (workerThreads > 0) {
            return workerThreads;
        }
        return Math.max(1, Math.min(4, Math.max(1, availableProcessors - 1)));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static long clamp(long v, long lo, long hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double clamp(double v, double lo, double hi) {
        if (Double.isNaN(v)) {
            return lo;
        }
        return Math.max(lo, Math.min(hi, v));
    }
}
