package com.arzh.vexor.logic;

/**
 * Settings for mob goal/AI-step throttling (lane 12).
 *
 * <p>This changes gameplay timing, so {@link #enabled} defaults to
 * {@code false} (explicit opt-in only) and presets must never turn it on,
 * matching the existing throttle rule in {@code HostConfig}: gameplay
 * throttles live outside the option catalog. There is deliberately no
 * preset, quality level, or "fastest" bundle that enables this.
 *
 * <p>Distances are in blocks (chunk = 16). Periods are in game ticks
 * (20 ticks = 1 second). The defaults are conservative starting points
 * for measurement, not measured optima: near mobs (within 3 chunks)
 * always run, the mid band runs its AI step about every 4 ticks, the
 * far band (beyond 6 chunks) about every 8 ticks, and no mob is held
 * longer than {@code maxSkipTicks} (1 second) without an AI step.
 * Vanilla already scans goals on alternate ticks, so a period of 2
 * would buy almost nothing while still stalling running goals in the
 * event-based wiring; see lanes/lane12/REPORT.md.
 */
public record MobGoalSettings(
        boolean enabled,
        double nearRadiusBlocks,
        int midPeriodTicks,
        double farRadiusBlocks,
        int farPeriodTicks,
        int maxSkipTicks,
        long hurtWindowTicks,
        int budgetPerTick) {

    /** 3 chunks: inside this, mobs always run their AI step. */
    public static final double DEFAULT_NEAR_RADIUS = 48.0;
    /** Mid band AI-step period: every 4 ticks (5 times/second). */
    public static final int DEFAULT_MID_PERIOD = 4;
    /** 6 chunks: beyond this, the far period applies. */
    public static final double DEFAULT_FAR_RADIUS = 96.0;
    /** Far band AI-step period: every 8 ticks (2.5 times/second). */
    public static final int DEFAULT_FAR_PERIOD = 8;
    /** Hard bound: every mob runs at least once per 20 ticks (1s). */
    public static final int DEFAULT_MAX_SKIP = 20;
    /** 5 seconds of post-damage exemption. */
    public static final long DEFAULT_HURT_WINDOW_TICKS = 100L;
    /** Cap on throttled-band AI steps admitted per tick (see TaskThrottle). */
    public static final int DEFAULT_BUDGET_PER_TICK = 256;

    public MobGoalSettings {
        if (!(nearRadiusBlocks > 0.0) || Double.isNaN(nearRadiusBlocks)) {
            throw new IllegalArgumentException("near radius must be positive");
        }
        if (!(farRadiusBlocks >= nearRadiusBlocks) || Double.isNaN(farRadiusBlocks)) {
            throw new IllegalArgumentException("far radius must be >= near radius");
        }
        if (midPeriodTicks < 1) {
            throw new IllegalArgumentException("mid period must be >= 1");
        }
        if (farPeriodTicks < midPeriodTicks) {
            throw new IllegalArgumentException("far period must be >= mid period");
        }
        if (maxSkipTicks < 1) {
            throw new IllegalArgumentException("max skip must be >= 1");
        }
        if (hurtWindowTicks < 0) {
            throw new IllegalArgumentException("hurt window must be >= 0");
        }
        if (budgetPerTick <= 0) {
            throw new IllegalArgumentException(
                    "budget must be positive; use enabled=false to disable");
        }
    }

    /** Default settings: feature OFF. Nothing is ever held with these. */
    public static MobGoalSettings disabledByDefault() {
        return new MobGoalSettings(false, DEFAULT_NEAR_RADIUS, DEFAULT_MID_PERIOD,
                DEFAULT_FAR_RADIUS, DEFAULT_FAR_PERIOD, DEFAULT_MAX_SKIP,
                DEFAULT_HURT_WINDOW_TICKS, DEFAULT_BUDGET_PER_TICK);
    }

    /** Copy with the opt-in flag changed; bands/periods preserved. */
    public MobGoalSettings withEnabled(boolean value) {
        return new MobGoalSettings(value, nearRadiusBlocks, midPeriodTicks,
                farRadiusBlocks, farPeriodTicks, maxSkipTicks,
                hurtWindowTicks, budgetPerTick);
    }
}
