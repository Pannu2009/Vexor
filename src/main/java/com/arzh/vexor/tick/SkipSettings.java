package com.arzh.vexor.tick;

/**
 * Configuration for entity tick/render skipping.
 *
 * <p>This is a gameplay-changing throttle: {@link #enabled} defaults to
 * {@code false} (opt-in only) and presets must never turn it on. Constants
 * are derived in docs/design/part3-entity-skip.md (chunk = 16 blocks,
 * 20 ticks per second).
 */
public record SkipSettings(
        boolean enabled,
        double nearRadiusBlocks,
        double renderSkipRadiusBlocks,
        long hurtWindowTicks,
        int runBudgetPerTick) {

    /** 2 chunks: inside this, entities always tick and render. */
    public static final double DEFAULT_NEAR_RADIUS = 32.0;
    /** 6 chunks: beyond this, rendering may be skipped when enabled. */
    public static final double DEFAULT_RENDER_SKIP_RADIUS = 96.0;
    /** 5 seconds at 20 ticks/s of post-damage exemption. */
    public static final long DEFAULT_HURT_WINDOW_TICKS = 100L;
    /** Generous safety-valve cap on non-exempt entity ticks per game tick. */
    public static final int DEFAULT_RUN_BUDGET = 512;

    public SkipSettings {
        if (!(nearRadiusBlocks > 0.0) || Double.isNaN(nearRadiusBlocks)) {
            throw new IllegalArgumentException("near radius must be positive");
        }
        if (!(renderSkipRadiusBlocks >= nearRadiusBlocks)
                || Double.isNaN(renderSkipRadiusBlocks)) {
            throw new IllegalArgumentException(
                    "render-skip radius must be >= near radius");
        }
        if (hurtWindowTicks < 0) {
            throw new IllegalArgumentException("hurt window must be >= 0");
        }
        if (runBudgetPerTick <= 0) {
            throw new IllegalArgumentException(
                    "run budget must be positive; use enabled=false to disable");
        }
    }

    /** Default settings: feature OFF. Nothing is ever skipped with these. */
    public static SkipSettings disabledByDefault() {
        return new SkipSettings(false, DEFAULT_NEAR_RADIUS,
                DEFAULT_RENDER_SKIP_RADIUS, DEFAULT_HURT_WINDOW_TICKS,
                DEFAULT_RUN_BUDGET);
    }

    /** Copy with the opt-in flag changed; radii/budget preserved. */
    public SkipSettings withEnabled(boolean value) {
        return new SkipSettings(value, nearRadiusBlocks, renderSkipRadiusBlocks,
                hurtWindowTicks, runBudgetPerTick);
    }
}
