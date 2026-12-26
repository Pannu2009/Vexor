package com.arzh.vexor.feature.visual;

import java.util.Locale;

/**
 * Pure fog-distance decision by quality mode. No Minecraft classes: the
 * client adapter supplies vanilla's fog start/end (blocks) and the render
 * distance (blocks), and applies the result only when
 * {@link Decision#override()} is true.
 *
 * <p>Fail-open by construction: {@link Quality#VANILLA}, a null quality,
 * special fog (blindness, darkness, water, lava, powder snow — anything
 * vanilla drives from gameplay rather than view distance), and any
 * degenerate vanilla input all mean "leave vanilla fog alone".
 *
 * <p>Quality trades view clarity against hiding the chunk edge:
 * PERFORMANCE pulls fog in so the edge of the loaded world is fully fogged
 * well inside render distance, BALANCED fogs just at that edge, EXTENDED
 * pushes fog past it for a clearer view, and OFF moves fog beyond render
 * distance entirely. Fog distance alone does not change what is rendered;
 * it only changes how the distance reads.
 */
public final class FogLogic {
    public enum Quality { VANILLA, PERFORMANCE, BALANCED, EXTENDED, OFF }

    /**
     * @param override  false = keep vanilla fog; start/end then echo the
     *                  (sanitised) vanilla values and must be ignored
     * @param startBlocks distance where fog begins; always &gt;= 0
     * @param endBlocks   distance where fog is total; always &gt; start
     *                    when override is true
     */
    public record Decision(boolean override, double startBlocks, double endBlocks) {}

    // Fractions of render distance, chosen so end distances are monotonic
    // in quality: PERFORMANCE <= BALANCED <= vanilla <= EXTENDED, OFF last.
    public static final double PERFORMANCE_END_FACTOR = 0.65;
    public static final double PERFORMANCE_START_FACTOR = 0.45; // of end
    public static final double BALANCED_END_FACTOR = 0.90;
    public static final double BALANCED_START_FACTOR = 0.65;    // of end
    public static final double EXTENDED_END_FACTOR = 1.25;
    public static final double EXTENDED_START_FACTOR = 0.85;    // of render distance

    /** Fog never ends closer than this, however small the render distance. */
    public static final double MIN_END_BLOCKS = 16.0;

    private FogLogic() {}

    /** Config-string parse; anything unrecognised means vanilla fog. */
    public static Quality fromConfig(String value) {
        if (value == null) return Quality.VANILLA;
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "performance", "fast", "low" -> Quality.PERFORMANCE;
            case "balanced", "medium" -> Quality.BALANCED;
            case "extended", "far", "clear", "high" -> Quality.EXTENDED;
            case "off", "disabled", "none" -> Quality.OFF;
            default -> Quality.VANILLA;
        };
    }

    public static Decision decide(Quality quality, double vanillaStartBlocks,
                                  double vanillaEndBlocks, double renderDistanceBlocks) {
        return decide(quality, vanillaStartBlocks, vanillaEndBlocks, renderDistanceBlocks, false);
    }

    /**
     * @param specialFog true when vanilla fog is gameplay-driven (blindness,
     *                   darkness, submersion, ...); never overridden, so
     *                   those effects keep their exact vanilla strength
     */
    public static Decision decide(Quality quality, double vanillaStartBlocks,
                                  double vanillaEndBlocks, double renderDistanceBlocks,
                                  boolean specialFog) {
        if (!Double.isFinite(vanillaStartBlocks) || !Double.isFinite(vanillaEndBlocks)
                || vanillaStartBlocks < 0 || vanillaEndBlocks <= vanillaStartBlocks) {
            return new Decision(false, 0.0, 0.0);
        }
        if (quality == null || quality == Quality.VANILLA || specialFog) {
            return new Decision(false, vanillaStartBlocks, vanillaEndBlocks);
        }
        // Unknown render distance: scale off vanilla's own end instead.
        double reference = Double.isFinite(renderDistanceBlocks) && renderDistanceBlocks > 0
                ? renderDistanceBlocks : vanillaEndBlocks;

        return switch (quality) {
            case PERFORMANCE -> closer(vanillaEndBlocks, reference,
                    PERFORMANCE_END_FACTOR, PERFORMANCE_START_FACTOR);
            case BALANCED -> closer(vanillaEndBlocks, reference,
                    BALANCED_END_FACTOR, BALANCED_START_FACTOR);
            case EXTENDED -> {
                double end = Math.max(vanillaEndBlocks, EXTENDED_END_FACTOR * reference);
                double start = Math.max(vanillaStartBlocks, EXTENDED_START_FACTOR * reference);
                if (start >= end) start = EXTENDED_START_FACTOR * end;
                yield new Decision(true, start, end);
            }
            case OFF -> {
                // Fog starts no nearer than anything that can be drawn, so
                // the fog factor is 0 across the whole rendered world.
                double start = Math.max(vanillaEndBlocks, reference);
                double end = start + Math.max(32.0, 0.5 * start);
                yield new Decision(true, start, end);
            }
            case VANILLA -> new Decision(false, vanillaStartBlocks, vanillaEndBlocks);
        };
    }

    /** Pull fog in, but never push it past where vanilla already ends it. */
    private static Decision closer(double vanillaEnd, double reference,
                                   double endFactor, double startFactor) {
        double end = Math.min(vanillaEnd, Math.max(MIN_END_BLOCKS, endFactor * reference));
        return new Decision(true, startFactor * end, end);
    }

    /**
     * Linear fog factor in [0, 1]: 0 at/before start, 1 at/after end.
     * Degenerate input yields 0 (clear) rather than fogging everything.
     */
    public static double fogFactor(double distanceBlocks, double startBlocks, double endBlocks) {
        if (!Double.isFinite(distanceBlocks) || !Double.isFinite(startBlocks)
                || !Double.isFinite(endBlocks) || endBlocks <= startBlocks) {
            return 0.0;
        }
        if (distanceBlocks <= startBlocks) return 0.0;
        if (distanceBlocks >= endBlocks) return 1.0;
        return (distanceBlocks - startBlocks) / (endBlocks - startBlocks);
    }

    /** True only when a valid fog range fully covers the distance. */
    public static boolean isFullyFogged(double distanceBlocks, double startBlocks, double endBlocks) {
        return Double.isFinite(distanceBlocks)
                && Double.isFinite(startBlocks) && Double.isFinite(endBlocks)
                && endBlocks > startBlocks && distanceBlocks >= endBlocks;
    }
}
