package com.arzh.chronicx.config;

import java.util.Objects;

/**
 * ChronicX renderer configuration: immutable value object.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Implements ChronicX-SPEC.md section 9 (configuration surface).
 * Clean-room: written from the behaviour spec and general knowledge only;
 * no Sodium or Vexor client code was consulted or copied.
 *
 * <p>All numeric values are clamped into their documented range at
 * construction, so an instance can never hold an out-of-range value.
 * Defaults aim for vanilla visual parity.
 */
public final class ChronicConfig {

    /** How translucent geometry is ordered back-to-front (spec section 6). */
    public enum TranslucentSorting { OFF, SECTION, QUAD }

    /** Smooth lighting: follow the vanilla setting unless overridden. */
    public enum SmoothLightingMode { FOLLOW_VANILLA, ON, OFF }

    /** Leaves quality: follow the vanilla graphics setting unless overridden. */
    public enum LeavesMode { FOLLOW_VANILLA, FAST, FANCY }

    public static final int MIN_WORKER_THREADS = 0;   // 0 = auto
    public static final int MAX_WORKER_THREADS = 32;
    public static final int MIN_UPLOAD_BUDGET_MS = 1;
    public static final int MAX_UPLOAD_BUDGET_MS = 50;
    public static final int MIN_UPDATE_SPEED = 1;
    public static final int MAX_UPDATE_SPEED = 5;

    private final int workerThreads;
    private final boolean occlusionCulling;
    private final TranslucentSorting translucentSorting;
    private final int uploadBudgetMs;
    private final int chunkUpdateSpeed;
    private final boolean debugOverlay;
    private final SmoothLightingMode smoothLightingMode;
    private final LeavesMode leavesMode;

    private ChronicConfig(Builder b) {
        this.workerThreads = clamp(b.workerThreads, MIN_WORKER_THREADS, MAX_WORKER_THREADS);
        this.occlusionCulling = b.occlusionCulling;
        this.translucentSorting = Objects.requireNonNull(b.translucentSorting, "translucentSorting");
        this.uploadBudgetMs = clamp(b.uploadBudgetMs, MIN_UPLOAD_BUDGET_MS, MAX_UPLOAD_BUDGET_MS);
        this.chunkUpdateSpeed = clamp(b.chunkUpdateSpeed, MIN_UPDATE_SPEED, MAX_UPDATE_SPEED);
        this.debugOverlay = b.debugOverlay;
        this.smoothLightingMode = Objects.requireNonNull(b.smoothLightingMode, "smoothLightingMode");
        this.leavesMode = Objects.requireNonNull(b.leavesMode, "leavesMode");
    }

    public static ChronicConfig defaults() {
        return new Builder().build();
    }

    public Builder toBuilder() {
        Builder b = new Builder();
        b.workerThreads = workerThreads;
        b.occlusionCulling = occlusionCulling;
        b.translucentSorting = translucentSorting;
        b.uploadBudgetMs = uploadBudgetMs;
        b.chunkUpdateSpeed = chunkUpdateSpeed;
        b.debugOverlay = debugOverlay;
        b.smoothLightingMode = smoothLightingMode;
        b.leavesMode = leavesMode;
        return b;
    }

    static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    /**
     * Worker count to actually run: the configured value, or for auto (0)
     * one less than the processor count, bounded to [1, 16], so the render
     * thread always keeps a core.
     */
    public int resolvedWorkerThreads(int availableProcessors) {
        if (workerThreads > 0) {
            return workerThreads;
        }
        int auto = availableProcessors <= 1 ? 1 : availableProcessors - 1;
        return clamp(auto, 1, 16);
    }

    public int workerThreads() { return workerThreads; }
    public boolean occlusionCulling() { return occlusionCulling; }
    public TranslucentSorting translucentSorting() { return translucentSorting; }
    public int uploadBudgetMs() { return uploadBudgetMs; }
    public int chunkUpdateSpeed() { return chunkUpdateSpeed; }
    public boolean debugOverlay() { return debugOverlay; }
    public SmoothLightingMode smoothLightingMode() { return smoothLightingMode; }
    public LeavesMode leavesMode() { return leavesMode; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ChronicConfig)) return false;
        ChronicConfig c = (ChronicConfig) o;
        return workerThreads == c.workerThreads
                && occlusionCulling == c.occlusionCulling
                && translucentSorting == c.translucentSorting
                && uploadBudgetMs == c.uploadBudgetMs
                && chunkUpdateSpeed == c.chunkUpdateSpeed
                && debugOverlay == c.debugOverlay
                && smoothLightingMode == c.smoothLightingMode
                && leavesMode == c.leavesMode;
    }

    @Override
    public int hashCode() {
        return Objects.hash(workerThreads, occlusionCulling, translucentSorting,
                uploadBudgetMs, chunkUpdateSpeed, debugOverlay,
                smoothLightingMode, leavesMode);
    }

    @Override
    public String toString() {
        return "ChronicConfig{workerThreads=" + workerThreads
                + ", occlusionCulling=" + occlusionCulling
                + ", translucentSorting=" + translucentSorting
                + ", uploadBudgetMs=" + uploadBudgetMs
                + ", chunkUpdateSpeed=" + chunkUpdateSpeed
                + ", debugOverlay=" + debugOverlay
                + ", smoothLightingMode=" + smoothLightingMode
                + ", leavesMode=" + leavesMode + '}';
    }

    public static final class Builder {
        private int workerThreads = 0;
        private boolean occlusionCulling = true;
        private TranslucentSorting translucentSorting = TranslucentSorting.QUAD;
        private int uploadBudgetMs = 3;
        private int chunkUpdateSpeed = 3;
        private boolean debugOverlay = false;
        private SmoothLightingMode smoothLightingMode = SmoothLightingMode.FOLLOW_VANILLA;
        private LeavesMode leavesMode = LeavesMode.FOLLOW_VANILLA;

        public Builder workerThreads(int v) { this.workerThreads = v; return this; }
        public Builder occlusionCulling(boolean v) { this.occlusionCulling = v; return this; }
        public Builder translucentSorting(TranslucentSorting v) { this.translucentSorting = v; return this; }
        public Builder uploadBudgetMs(int v) { this.uploadBudgetMs = v; return this; }
        public Builder chunkUpdateSpeed(int v) { this.chunkUpdateSpeed = v; return this; }
        public Builder debugOverlay(boolean v) { this.debugOverlay = v; return this; }
        public Builder smoothLightingMode(SmoothLightingMode v) { this.smoothLightingMode = v; return this; }
        public Builder leavesMode(LeavesMode v) { this.leavesMode = v; return this; }

        public ChronicConfig build() { return new ChronicConfig(this); }
    }
}
