/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves Balanced / Fastest / BestVideo against the scanned pack and the
 * machine, instead of shipping one fixed table for everyone.
 *
 * <p>Core idea: {@code headroom = hardwareScore - packPressure}. Balanced
 * render distance slides with headroom; Fastest and BestVideo are derived
 * from the Balanced value so the three presets can never cross over
 * (Fastest &le; Balanced &le; BestVideo in render distance, always).
 */
public final class AdaptivePresetEngine {

    public Recommendation recommend(Preset preset, ScanReport report,
                                    HardwareProfile hardware, VideoSettings current) {
        int pressure = report == null ? 0 : report.aggregateScore();
        int hw = hardware == null ? HardwareProfile.mid().score() : hardware.score();
        int headroom = hw - pressure;

        int balancedRender = clamp(8 + Math.floorDiv(headroom, 12), 4, 16);

        VideoSettings settings = switch (preset) {
            case FASTEST -> fastest(balancedRender);
            case BALANCED -> balanced(balancedRender, headroom, hardware);
            case BEST_VIDEO -> bestVideo(balancedRender, pressure, hardware);
        };

        List<String> rationale = new ArrayList<>();
        rationale.add("preset " + preset.displayName());
        rationale.add("pack pressure " + pressure + "/100"
                + (report == null ? "" : " (grade " + report.grade() + ", " + report.totalMods() + " mods)"));
        rationale.add("hardware score " + hw + "/100, headroom " + headroom);
        rationale.add("render distance " + settings.renderDistance()
                + " (Balanced anchor " + balancedRender + ")");

        List<String> warnings = new ArrayList<>();
        if (report != null) {
            report.ratings().stream()
                    .filter(r -> r.advice() == ModRating.Advice.CONSIDER_DISABLING)
                    .limit(3)
                    .forEach(r -> warnings.add("heavy mod '" + r.mod().id() + "' rated "
                            + r.score() + "/100 (" + r.grade() + ") — consider disabling it yourself"));
        }
        if (preset == Preset.BEST_VIDEO && pressure >= 60) {
            warnings.add("BestVideo on a heavy pack (pressure " + pressure + ") may not hold a stable frame rate");
        }
        if (hardware != null && hardware.ramGb() < 8) {
            warnings.add("under 8 GB RAM: large packs may stutter regardless of video settings");
        }

        VideoSettings from = current == null ? VideoSettings.defaults() : current;
        return new Recommendation(preset, settings, SettingsDiff.between(from, settings),
                pressure, hw, rationale, warnings);
    }

    /**
     * All three presets at once, for a preset-picker UI. Iteration order is
     * always {@code Preset.values()} order (EnumMap), never shuffled between
     * launches the way Map.copyOf would be.
     */
    public Map<Preset, Recommendation> recommendAll(ScanReport report,
                                                    HardwareProfile hardware, VideoSettings current) {
        EnumMap<Preset, Recommendation> out = new EnumMap<>(Preset.class);
        for (Preset p : Preset.values()) out.put(p, recommend(p, report, hardware, current));
        return Collections.unmodifiableMap(out);
    }

    private VideoSettings fastest(int balancedRender) {
        int render = clamp(balancedRender - 4, 4, 8);
        return VideoSettings.builder()
                .renderDistance(render)
                .simulationDistance(clamp(render - 1, 4, 6))
                .entityDistancePercent(50)
                .maxFps(260) // unlimited
                .mipmapLevels(0)
                .biomeBlendRadius(0)
                .graphics(VideoSettings.GraphicsMode.FAST)
                .particles(VideoSettings.ParticleLevel.MINIMAL)
                .clouds(VideoSettings.CloudMode.OFF)
                .smoothLighting(false)
                .vsync(false)
                .entityShadows(false)
                .build();
    }

    private VideoSettings balanced(int render, int headroom, HardwareProfile hardware) {
        boolean comfortable = headroom >= 0;
        return VideoSettings.builder()
                .renderDistance(render)
                .simulationDistance(clamp(render - 2, 4, 12))
                .entityDistancePercent(comfortable ? 100 : 75)
                .maxFps(120)
                .mipmapLevels(comfortable ? 4 : 2)
                .biomeBlendRadius(comfortable ? 2 : 1)
                .graphics(comfortable ? VideoSettings.GraphicsMode.FANCY : VideoSettings.GraphicsMode.FAST)
                .particles(VideoSettings.ParticleLevel.DECREASED)
                .clouds(VideoSettings.CloudMode.FAST)
                .smoothLighting(true)
                .vsync(true)
                .entityShadows(headroom > 20)
                .build();
    }

    private VideoSettings bestVideo(int balancedRender, int pressure, HardwareProfile hardware) {
        int render = clamp(balancedRender + 4, 8, 24);
        boolean strongGpu = hardware != null
                && (hardware.gpuTier() == HardwareProfile.GpuTier.HIGH
                || hardware.gpuTier() == HardwareProfile.GpuTier.ULTRA);
        boolean ultra = hardware != null && hardware.gpuTier() == HardwareProfile.GpuTier.ULTRA;
        return VideoSettings.builder()
                .renderDistance(render)
                .simulationDistance(clamp(render - 2, 6, 16))
                .entityDistancePercent(ultra ? 300 : 200)
                .maxFps(120) // capped for stable frame pacing in recordings
                .mipmapLevels(4)
                .biomeBlendRadius(ultra && pressure < 40 ? 7 : 5)
                .graphics(strongGpu && pressure < 70
                        ? VideoSettings.GraphicsMode.FABULOUS : VideoSettings.GraphicsMode.FANCY)
                .particles(VideoSettings.ParticleLevel.ALL)
                .clouds(VideoSettings.CloudMode.FANCY)
                .smoothLighting(true)
                .vsync(true)
                .entityShadows(true)
                .build();
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
