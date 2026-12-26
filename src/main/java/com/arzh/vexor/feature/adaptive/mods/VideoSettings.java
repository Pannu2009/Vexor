/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

/**
 * Loader-agnostic snapshot of the video options VEXOR is allowed to tune.
 * Values are clamped to sane ranges on construction, so a preset can never
 * produce an out-of-range option. {@code maxFps == 260} means "unlimited"
 * by convention (documented in SPEC.md).
 */
public record VideoSettings(
        int renderDistance,
        int simulationDistance,
        int entityDistancePercent,
        int maxFps,
        int mipmapLevels,
        int biomeBlendRadius,
        GraphicsMode graphics,
        ParticleLevel particles,
        CloudMode clouds,
        boolean smoothLighting,
        boolean vsync,
        boolean entityShadows) {

    public enum GraphicsMode { FAST, FANCY, FABULOUS }
    public enum ParticleLevel { MINIMAL, DECREASED, ALL }
    public enum CloudMode { OFF, FAST, FANCY }

    public VideoSettings {
        renderDistance = clamp(renderDistance, 2, 32);
        simulationDistance = clamp(simulationDistance, 2, 32);
        entityDistancePercent = clamp(entityDistancePercent, 50, 500);
        maxFps = clamp(maxFps, 10, 260);
        mipmapLevels = clamp(mipmapLevels, 0, 4);
        biomeBlendRadius = clamp(biomeBlendRadius, 0, 7);
        graphics = graphics == null ? GraphicsMode.FANCY : graphics;
        particles = particles == null ? ParticleLevel.ALL : particles;
        clouds = clouds == null ? CloudMode.FANCY : clouds;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    public static VideoSettings defaults() {
        return new VideoSettings(12, 12, 100, 120, 4, 2,
                GraphicsMode.FANCY, ParticleLevel.ALL, CloudMode.FANCY, true, true, true);
    }

    public Builder toBuilder() {
        return new Builder()
                .renderDistance(renderDistance).simulationDistance(simulationDistance)
                .entityDistancePercent(entityDistancePercent).maxFps(maxFps)
                .mipmapLevels(mipmapLevels).biomeBlendRadius(biomeBlendRadius)
                .graphics(graphics).particles(particles).clouds(clouds)
                .smoothLighting(smoothLighting).vsync(vsync).entityShadows(entityShadows);
    }

    public static Builder builder() { return defaults().toBuilder(); }

    public static final class Builder {
        private int renderDistance, simulationDistance, entityDistancePercent, maxFps, mipmapLevels, biomeBlendRadius;
        private GraphicsMode graphics;
        private ParticleLevel particles;
        private CloudMode clouds;
        private boolean smoothLighting, vsync, entityShadows;
        public Builder renderDistance(int v) { renderDistance = v; return this; }
        public Builder simulationDistance(int v) { simulationDistance = v; return this; }
        public Builder entityDistancePercent(int v) { entityDistancePercent = v; return this; }
        public Builder maxFps(int v) { maxFps = v; return this; }
        public Builder mipmapLevels(int v) { mipmapLevels = v; return this; }
        public Builder biomeBlendRadius(int v) { biomeBlendRadius = v; return this; }
        public Builder graphics(GraphicsMode v) { graphics = v; return this; }
        public Builder particles(ParticleLevel v) { particles = v; return this; }
        public Builder clouds(CloudMode v) { clouds = v; return this; }
        public Builder smoothLighting(boolean v) { smoothLighting = v; return this; }
        public Builder vsync(boolean v) { vsync = v; return this; }
        public Builder entityShadows(boolean v) { entityShadows = v; return this; }
        public VideoSettings build() {
            return new VideoSettings(renderDistance, simulationDistance, entityDistancePercent,
                    maxFps, mipmapLevels, biomeBlendRadius, graphics, particles, clouds,
                    smoothLighting, vsync, entityShadows);
        }
    }
}
