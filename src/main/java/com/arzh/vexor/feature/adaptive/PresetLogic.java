package com.arzh.vexor.feature.adaptive;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure preset values: Fastest (Best FPS), Balanced and Best Video (Best Look).
 *
 * <p>Values only — this class reads and writes no config and touches no
 * Minecraft types, so a caller decides how (and whether) to apply them.
 * Balanced mirrors the current {@code VexorConfig} defaults for every field
 * that exists there, so applying Balanced is a no-op on a fresh install.
 * Presets deliberately exclude gameplay/server settings (simulation
 * distance, XP merging), one-time or annoyance toggles (tutorial, popups)
 * and frame-rate caps: a preset changes how the game looks and how much
 * the client draws, nothing else.
 */
public final class PresetLogic {

    /** The three presets, cheapest first. Display names: Fastest / Balanced / Best Video. */
    public enum Preset {
        BEST_FPS("Fastest"),
        BALANCED("Balanced"),
        BEST_LOOK("Best Video");

        private final String displayName;
        Preset(String displayName) { this.displayName = displayName; }
        public String displayName() { return displayName; }
    }

    /** Vanilla particle setting, cheapest first. */
    public enum ParticleLevel {
        MINIMAL,
        DECREASED,
        ALL
    }

    /** Vanilla cloud setting, cheapest first. */
    public enum CloudMode {
        OFF,
        FAST,
        FANCY
    }

    /** Vanilla graphics mode, cheapest first. */
    public enum GraphicsMode {
        FAST,
        FANCY,
        FABULOUS
    }

    /**
     * One preset's full value set.
     *
     * @param renderDistanceChunks chunk render distance, 2-32
     * @param entityDrawDistanceBlocks entity culling limit; 0 = no limit
     * @param blockEntityDrawDistanceBlocks block-entity culling limit; 0 = no limit
     * @param entityDistanceScalingPercent vanilla entity distance scaling, 50-500
     * @param hideEntitiesBehindWalls occlusion-cull fully hidden entities
     * @param hideBacksOfPaintingsAndItemFrames skip back faces of flat decorations
     * @param showRainAndSnow draw weather particles (weather still happens)
     * @param particleLevel vanilla particle amount
     * @param cloudMode vanilla cloud style
     * @param graphicsMode vanilla graphics mode
     * @param ambientOcclusion smooth lighting / ambient occlusion on
     * @param entityShadows draw entity blob shadows
     * @param mipmapLevels texture mipmap levels, 0-4
     * @param biomeBlendRadius biome colour blend radius, 0-7
     * @param skipEmptyParticles skip spawning empty (null) particles
     * @param skipFovEffectWhenOff skip the FOV-effect maths when it is already off
     */
    public record Values(
            int renderDistanceChunks,
            int entityDrawDistanceBlocks,
            int blockEntityDrawDistanceBlocks,
            int entityDistanceScalingPercent,
            boolean hideEntitiesBehindWalls,
            boolean hideBacksOfPaintingsAndItemFrames,
            boolean showRainAndSnow,
            ParticleLevel particleLevel,
            CloudMode cloudMode,
            GraphicsMode graphicsMode,
            boolean ambientOcclusion,
            boolean entityShadows,
            int mipmapLevels,
            int biomeBlendRadius,
            boolean skipEmptyParticles,
            boolean skipFovEffectWhenOff) {

        public Values {
            if (renderDistanceChunks < 2 || renderDistanceChunks > 32) {
                throw new IllegalArgumentException(
                        "renderDistanceChunks out of range 2-32: " + renderDistanceChunks);
            }
            if (entityDrawDistanceBlocks < 0 || blockEntityDrawDistanceBlocks < 0) {
                throw new IllegalArgumentException("draw distances must be >= 0 (0 = no limit)");
            }
            if (entityDistanceScalingPercent < 50 || entityDistanceScalingPercent > 500) {
                throw new IllegalArgumentException(
                        "entityDistanceScalingPercent out of range 50-500: "
                                + entityDistanceScalingPercent);
            }
            Objects.requireNonNull(particleLevel, "particleLevel");
            Objects.requireNonNull(cloudMode, "cloudMode");
            Objects.requireNonNull(graphicsMode, "graphicsMode");
            if (mipmapLevels < 0 || mipmapLevels > 4) {
                throw new IllegalArgumentException("mipmapLevels out of range 0-4: " + mipmapLevels);
            }
            if (biomeBlendRadius < 0 || biomeBlendRadius > 7) {
                throw new IllegalArgumentException(
                        "biomeBlendRadius out of range 0-7: " + biomeBlendRadius);
            }
        }
    }

    /**
     * Cheapest drawing: short render/draw distances, minimal particles, no
     * clouds, fast graphics, no ambient occlusion or entity shadows, rain
     * and snow hidden. The two provable no-op skips stay on in every preset.
     */
    public static final Values BEST_FPS = new Values(
            6, 48, 48, 50,
            true, true, false,
            ParticleLevel.MINIMAL, CloudMode.OFF, GraphicsMode.FAST,
            false, false, 0, 0,
            true, true);

    /** Middle ground; culling distances and toggles match config defaults. */
    public static final Values BALANCED = new Values(
            12, 80, 80, 100,
            true, true, true,
            ParticleLevel.DECREASED, CloudMode.FAST, GraphicsMode.FANCY,
            true, true, 4, 2,
            true, true);

    /**
     * Fullest drawing: long render/draw distances, all particles, fancy
     * clouds and graphics, occlusion culling off so nothing is ever hidden.
     */
    public static final Values BEST_LOOK = new Values(
            16, 160, 160, 150,
            false, false, true,
            ParticleLevel.ALL, CloudMode.FANCY, GraphicsMode.FABULOUS,
            true, true, 4, 5,
            true, true);

    private PresetLogic() {}

    /** Values for a preset; {@code null} falls back to Balanced (safe default). */
    public static Values valuesFor(Preset preset) {
        if (preset == null) return BALANCED;
        return switch (preset) {
            case BEST_FPS -> BEST_FPS;
            case BALANCED -> BALANCED;
            case BEST_LOOK -> BEST_LOOK;
        };
    }

    /**
     * Parse a preset name tolerantly ("best-fps", "Best FPS", "fps",
     * "balanced", "best look", "quality" all work). Unknown or null input
     * yields empty so the caller chooses the fallback.
     */
    public static Optional<Preset> parse(String name) {
        if (name == null) return Optional.empty();
        String key = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return switch (key) {
            case "bestfps", "fps", "fastest", "performance" -> Optional.of(Preset.BEST_FPS);
            case "balanced", "balance" -> Optional.of(Preset.BALANCED);
            case "bestlook", "look", "quality", "bestquality", "bestvideo", "video" -> Optional.of(Preset.BEST_LOOK);
            default -> Optional.empty();
        };
    }

    /**
     * Which preset a value set exactly matches, if any. Empty means the
     * user has tweaked something — the UI should show "Custom".
     */
    public static Optional<Preset> matching(Values values) {
        if (values == null) return Optional.empty();
        if (values.equals(BEST_FPS)) return Optional.of(Preset.BEST_FPS);
        if (values.equals(BALANCED)) return Optional.of(Preset.BALANCED);
        if (values.equals(BEST_LOOK)) return Optional.of(Preset.BEST_LOOK);
        return Optional.empty();
    }
}
