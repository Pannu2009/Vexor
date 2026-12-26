package com.arzh.vexor.client.render.screen;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;

/**
 * Applies {@link QualityPreset} value bundles through {@link SettingsAccess}.
 *
 * <p>Values are reasoned from cost shape, not copied from any other mod:
 * section count grows with the square of render distance, so that slider is
 * the main lever; shadows/particles/clouds are per-frame fill costs;
 * mipmaps trade memory for texture quality. The perf overlay and GUI scale
 * are user-interface preferences and are deliberately left untouched.
 *
 * <p>The bundle is complete: it also writes the renderer-only ids
 * {@code resort_translucent} and {@code sight_visit_cap} (accepted by
 * host/settings.ScreenAdapter, carried through the draft by
 * DraftSettings), so a preset applied from the screen produces exactly
 * the bundle UnifiedSettings.applyPreset produces. Before this, the
 * screen path silently left resort on for FASTEST and left a stale
 * custom sight cap in place when the radius did not change.
 */
public final class PresetDeck {

    private PresetDeck() {}

    public static void apply(QualityPreset preset, SettingsAccess settings) {
        switch (preset) {
            case FASTEST -> {
                // 6-chunk radius = 13x13 columns, roughly a quarter of the
                // sections of the balanced 12. Everything fill-heavy off.
                settings.setStepped("render_distance", 6);
                settings.setStepped("simulation_distance", 5);
                settings.setStepped("biome_blend", 0);
                settings.setChoice("clouds", 0);        // off
                settings.setToggle("fancy_leaves", false);
                settings.setToggle("smooth_lighting", false);
                settings.setToggle("entity_shadows", false);
                settings.setStepped("mipmap_levels", 0);
                settings.setChoice("particles", 0);     // minimal
                settings.setToggle("weather_effects", false);
                settings.setToggle("vignette", false);
                settings.setStepped("frame_cap", 0);    // uncapped
                settings.setToggle("vsync", false);
                settings.setToggle("occlusion_culling", true);
                settings.setToggle("resort_translucent", false);
                settings.setStepped("sight_visit_cap",
                        VexorSettings.derivedSightVisitCap(6));
            }
            case BALANCED -> {
                settings.setStepped("render_distance", 12);
                settings.setStepped("simulation_distance", 10);
                settings.setStepped("biome_blend", 2);
                settings.setChoice("clouds", 1);        // flat
                settings.setToggle("fancy_leaves", true);
                settings.setToggle("smooth_lighting", true);
                settings.setToggle("entity_shadows", true);
                settings.setStepped("mipmap_levels", 4);
                settings.setChoice("particles", 1);     // reduced
                settings.setToggle("weather_effects", true);
                settings.setToggle("vignette", true);
                settings.setStepped("frame_cap", 0);
                settings.setToggle("vsync", false);
                settings.setToggle("occlusion_culling", true);
                settings.setToggle("resort_translucent", true);
                settings.setStepped("sight_visit_cap",
                        VexorSettings.derivedSightVisitCap(12));
            }
            case BEST_VIDEO -> {
                // 20-chunk radius for vista shots; vsync on and a 60 cap
                // because recording wants even frame pacing over raw rate.
                settings.setStepped("render_distance", 20);
                settings.setStepped("simulation_distance", 12);
                settings.setStepped("biome_blend", 5);
                settings.setChoice("clouds", 2);        // volumetric
                settings.setToggle("fancy_leaves", true);
                settings.setToggle("smooth_lighting", true);
                settings.setToggle("entity_shadows", true);
                settings.setStepped("mipmap_levels", 4);
                settings.setChoice("particles", 2);     // all
                settings.setToggle("weather_effects", true);
                settings.setToggle("vignette", true);
                settings.setStepped("frame_cap", 60);
                settings.setToggle("vsync", true);
                settings.setToggle("occlusion_culling", true);
                settings.setToggle("resort_translucent", true);
                settings.setStepped("sight_visit_cap",
                        VexorSettings.derivedSightVisitCap(20));
            }
        }
    }
}
