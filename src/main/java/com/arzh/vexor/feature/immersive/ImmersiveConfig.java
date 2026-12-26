/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

/**
 * Immutable settings for distance-based tick/render scaling.
 *
 * <p>Every factory in this class returns a <b>disabled</b> config. Scaling is
 * gameplay-affecting, so turning it on always requires an explicit
 * {@link #withEnabled(boolean) withEnabled(true)} call by the integrator,
 * driven by an opt-in user/server setting.
 *
 * @param enabled            master switch; {@code false} means "behave exactly like vanilla"
 * @param nearRadius         blocks; at or inside this radius everything runs at full rate
 * @param midRadius          blocks; outer edge of the mid band
 * @param farRadius          blocks; outer edge of the far band (beyond it is extreme)
 * @param midTickInterval    tick every N ticks in the mid band
 * @param farTickInterval    tick every N ticks in the far band
 * @param extremeTickInterval tick every N ticks in the extreme band
 * @param hysteresisMargin   fraction (0..0.15) a subject must cross a band edge by
 *                           before its tracked band changes; prevents boundary flicker.
 *                           Also validated against radii separation, so hysteresis
 *                           can never pin a subject a whole band from its raw band
 */
public record ImmersiveConfig(
        boolean enabled,
        double nearRadius,
        double midRadius,
        double farRadius,
        int midTickInterval,
        int farTickInterval,
        int extremeTickInterval,
        double hysteresisMargin) {

    // Floors/caps exist so a custom config cannot freeze near subjects:
    // full rate is guaranteed out to at least 16 blocks, the extreme band
    // cannot start before 64 blocks, and no band may tick slower than its
    // cap (mid 4, far 8, extreme 16) however the radii are set.
    public static final double MIN_NEAR_RADIUS = 16.0;
    public static final double MIN_MID_RADIUS = 32.0;
    public static final double MIN_FAR_RADIUS = 64.0;
    public static final int MAX_MID_INTERVAL = 4;
    public static final int MAX_FAR_INTERVAL = 8;
    public static final int MAX_EXTREME_INTERVAL = 16;
    public static final double MAX_HYSTERESIS_MARGIN = 0.15;

    public ImmersiveConfig {
        requireFinitePositive("nearRadius", nearRadius);
        requireFinitePositive("midRadius", midRadius);
        requireFinitePositive("farRadius", farRadius);
        requireAtLeast("nearRadius", nearRadius, MIN_NEAR_RADIUS);
        requireAtLeast("midRadius", midRadius, MIN_MID_RADIUS);
        requireAtLeast("farRadius", farRadius, MIN_FAR_RADIUS);
        if (!(nearRadius < midRadius && midRadius < farRadius)) {
            throw new IllegalArgumentException(
                    "radii must satisfy near < mid < far, got "
                            + nearRadius + " / " + midRadius + " / " + farRadius);
        }
        if (farRadius > 4096.0) {
            throw new IllegalArgumentException("farRadius above 4096 blocks is not supported: " + farRadius);
        }
        requireInterval("midTickInterval", midTickInterval, MAX_MID_INTERVAL);
        requireInterval("farTickInterval", farTickInterval, MAX_FAR_INTERVAL);
        requireInterval("extremeTickInterval", extremeTickInterval, MAX_EXTREME_INTERVAL);
        if (!(midTickInterval <= farTickInterval && farTickInterval <= extremeTickInterval)) {
            throw new IllegalArgumentException(
                    "tick intervals must be non-decreasing with distance, got "
                            + midTickInterval + " / " + farTickInterval + " / " + extremeTickInterval);
        }
        if (Double.isNaN(hysteresisMargin) || hysteresisMargin < 0.0
                || hysteresisMargin > MAX_HYSTERESIS_MARGIN) {
            throw new IllegalArgumentException(
                    "hysteresisMargin must be in [0, " + MAX_HYSTERESIS_MARGIN + "]: " + hysteresisMargin);
        }
        // Hysteresis must fit inside the gap between neighbouring radii.
        // Otherwise a tracked subject could stay pinned in a band whose
        // edge it is already well past (or well inside), indefinitely.
        requireMarginFits("nearRadius/midRadius", nearRadius, midRadius, hysteresisMargin);
        requireMarginFits("midRadius/farRadius", midRadius, farRadius, hysteresisMargin);
    }

    private static void requireAtLeast(String name, double value, double minimum) {
        if (value < minimum) {
            throw new IllegalArgumentException(name + " must be >= " + minimum + ": " + value);
        }
    }

    private static void requireMarginFits(String edges, double inner, double outer, double margin) {
        if (!(outer > inner * (1.0 + margin) && inner < outer * (1.0 - margin))) {
            throw new IllegalArgumentException(
                    "hysteresisMargin " + margin + " does not fit radii separation "
                            + edges + " = " + inner + " / " + outer
                            + "; widen the radii or lower the margin");
        }
    }

    private static void requireFinitePositive(String name, double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(name + " must be finite and > 0: " + value);
        }
    }

    private static void requireInterval(String name, int value, int cap) {
        // Per-band cap: a subject just past a band edge must never drop
        // straight to a near-freeze rate, whatever the custom config says.
        if (value < 1 || value > cap) {
            throw new IllegalArgumentException(name + " must be in [1, " + cap + "]: " + value);
        }
    }

    /** Balanced starting point. Disabled until explicitly enabled. */
    public static ImmersiveConfig defaults() {
        return new ImmersiveConfig(false, 32.0, 64.0, 128.0, 2, 4, 8, 0.08);
    }

    /** Gentler: full rate out to 48 blocks, mild slowdown beyond. Disabled. */
    public static ImmersiveConfig conservative() {
        return new ImmersiveConfig(false, 48.0, 96.0, 192.0, 1, 2, 4, 0.10);
    }

    /** Stronger slowdown for very weak hardware. Disabled; expect visible pop-in. */
    public static ImmersiveConfig aggressive() {
        return new ImmersiveConfig(false, 24.0, 48.0, 96.0, 3, 6, 12, 0.06);
    }

    public ImmersiveConfig withEnabled(boolean newEnabled) {
        return new ImmersiveConfig(newEnabled, nearRadius, midRadius, farRadius,
                midTickInterval, farTickInterval, extremeTickInterval, hysteresisMargin);
    }

    /** Squared band edges, so callers never need a square root per subject. */
    public double nearRadiusSquared() { return nearRadius * nearRadius; }
    public double midRadiusSquared() { return midRadius * midRadius; }
    public double farRadiusSquared() { return farRadius * farRadius; }

    public int tickIntervalFor(DistanceBand band) {
        return switch (band) {
            case NEAR -> 1;
            case MID -> midTickInterval;
            case FAR -> farTickInterval;
            case EXTREME -> extremeTickInterval;
        };
    }
}
