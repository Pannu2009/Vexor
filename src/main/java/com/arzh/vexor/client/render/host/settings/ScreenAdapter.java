package com.arzh.vexor.client.render.host.settings;

import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.screen.OptionCatalog;
import com.arzh.vexor.client.render.screen.SettingsAccess;

import java.util.Objects;

/**
 * Adapts {@link UnifiedSettings} to the screen's {@link SettingsAccess}
 * contract, so the settings screen (and its draft/commit flow) edits the
 * one unified schema instead of a disconnected copy.
 *
 * <p>Every option id in {@link OptionCatalog} is mapped — all 17, none
 * unmapped:
 * <ul>
 *   <li>toggles: {@code fancy_leaves}, {@code smooth_lighting},
 *       {@code entity_shadows}, {@code weather_effects}, {@code vignette},
 *       {@code vsync}, {@code occlusion_culling}, {@code perf_overlay}</li>
 *   <li>stepped: {@code render_distance} (re-derives the sight cap on
 *       change), {@code simulation_distance}, {@code biome_blend},
 *       {@code mipmap_levels}, {@code frame_cap}, {@code bake_workers}
 *       (onto {@code bakeThreads}), {@code gui_scale}</li>
 *   <li>choices: {@code clouds}, {@code particles} (enum ordinal is the
 *       catalog choice index, by construction)</li>
 * </ul>
 *
 * <p>Three renderer-only ids are also accepted, for callers outside the
 * catalog: {@code renderer_enabled} and {@code resort_translucent}
 * (toggles) and {@code sight_visit_cap} (stepped). They are not in the
 * catalog, so the screen never shows them; they exist so host code can
 * use the same id-based access for the fields the screen cannot reach.
 *
 * <p>Unknown ids read as {@code false}/{@code 0} and ignore writes,
 * matching the draft settings' fallback behaviour, so a stale screen
 * build cannot crash against a newer schema. Stepped writes are clamped
 * and snapped to the catalog's range/step grid (the catalog is the source
 * of truth for slider shape); choice writes are clamped to the choice
 * list. After every effective edit the preset label is refreshed, so
 * committing a draft that holds an exact preset bundle labels it as that
 * preset, and any later tweak flips {@code presetModified} on.
 */
public final class ScreenAdapter implements SettingsAccess {

    private final UnifiedSettings settings;

    public ScreenAdapter(UnifiedSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    /** The live schema behind this adapter. */
    public UnifiedSettings settings() {
        return settings;
    }

    /**
     * Apply a quality preset (Fastest / Balanced / Best Video) as the
     * full bundle, including {@code resortTranslucent}, which the
     * screen's preset deck cannot reach through catalog ids. There is
     * exactly one preset enum in the tree (the core one); the duplicate
     * screen enum from the unified overlay was skipped at merge and
     * must not be reintroduced. Presets never touch feature gates or
     * gameplay throttles (see {@link UnifiedSettings#applyPreset}).
     */
    public void applyPreset(QualityPreset preset) {
        if (preset == null) {
            return;
        }
        settings.applyPreset(preset);
    }

    /** Old name from before the duplicate-enum merge; use applyPreset. */
    @Deprecated
    public void applyScreenPreset(QualityPreset preset) {
        applyPreset(preset);
    }

    @Override
    public boolean getToggle(String optionId) {
        if (optionId == null) return false;
        return switch (optionId) {
            case "fancy_leaves" -> settings.fancyLeaves;
            case "smooth_lighting" -> settings.smoothLighting;
            case "entity_shadows" -> settings.entityShadows;
            case "weather_effects" -> settings.weatherEffects;
            case "vignette" -> settings.vignette;
            case "vsync" -> settings.vsync;
            case "occlusion_culling" -> settings.occlusionCulling;
            case "perf_overlay" -> settings.perfOverlay;
            case "renderer_enabled" -> settings.enabled;
            case "resort_translucent" -> settings.resortTranslucent;
            default -> false;
        };
    }

    @Override
    public void setToggle(String optionId, boolean value) {
        if (optionId == null) return;
        switch (optionId) {
            case "fancy_leaves" -> settings.fancyLeaves = value;
            case "smooth_lighting" -> settings.smoothLighting = value;
            case "entity_shadows" -> settings.entityShadows = value;
            case "weather_effects" -> settings.weatherEffects = value;
            case "vignette" -> settings.vignette = value;
            case "vsync" -> settings.vsync = value;
            case "occlusion_culling" -> settings.occlusionCulling = value;
            case "perf_overlay" -> settings.perfOverlay = value;
            case "renderer_enabled" -> settings.enabled = value;
            case "resort_translucent" -> settings.resortTranslucent = value;
            default -> {
                return; // unknown id: ignore, do not touch the label
            }
        }
        settings.refreshPresetLabel();
    }

    @Override
    public int getStepped(String optionId) {
        if (optionId == null) return 0;
        return switch (optionId) {
            case "render_distance" -> settings.renderDistanceSections;
            case "simulation_distance" -> settings.simulationDistance;
            case "biome_blend" -> settings.biomeBlend;
            case "mipmap_levels" -> settings.mipmapLevels;
            case "frame_cap" -> settings.frameCap;
            case "bake_workers" -> settings.bakeThreads;
            case "gui_scale" -> settings.guiScale;
            case "sight_visit_cap" -> settings.sightVisitCap;
            default -> 0;
        };
    }

    @Override
    public void setStepped(String optionId, int value) {
        if (optionId == null) return;
        int clamped = clampToCatalog(optionId, value);
        switch (optionId) {
            // Radius changes re-derive the sight cap; an unchanged radius
            // (draft commit writes every option) leaves a custom cap alone.
            case "render_distance" -> settings.setRenderDistanceSections(clamped);
            case "simulation_distance" -> settings.simulationDistance = clamped;
            case "biome_blend" -> settings.biomeBlend = clamped;
            case "mipmap_levels" -> settings.mipmapLevels = clamped;
            case "frame_cap" -> settings.frameCap = clamped;
            // Catalog slider range is 0..16 even though the schema allows
            // 64 from disk; clampToCatalog already applied the slider cap.
            case "bake_workers" -> settings.bakeThreads = clamped;
            case "gui_scale" -> settings.guiScale = clamped;
            case "sight_visit_cap" ->
                    settings.sightVisitCap = UnifiedSettings.clamp(value, 256, 262144);
            default -> {
                return;
            }
        }
        settings.refreshPresetLabel();
    }

    @Override
    public int getChoice(String optionId) {
        if (optionId == null) return 0;
        return switch (optionId) {
            case "clouds" -> settings.clouds.ordinal();
            case "particles" -> settings.particles.ordinal();
            default -> 0;
        };
    }

    @Override
    public void setChoice(String optionId, int choiceIndex) {
        if (optionId == null) return;
        switch (optionId) {
            case "clouds" -> settings.clouds = UnifiedSettings.Clouds.values()[
                    UnifiedSettings.clamp(choiceIndex, 0,
                            UnifiedSettings.Clouds.values().length - 1)];
            case "particles" -> settings.particles = UnifiedSettings.Particles.values()[
                    UnifiedSettings.clamp(choiceIndex, 0,
                            UnifiedSettings.Particles.values().length - 1)];
            default -> {
                return;
            }
        }
        settings.refreshPresetLabel();
    }

    /**
     * Clamp and snap a stepped value to the catalog's range/step grid,
     * anchored at the catalog minimum — the same rule the draft settings
     * apply, so a value means the same thing on both sides of a commit.
     * Non-catalog ids pass through unclamped (their own case clamps).
     */
    private static int clampToCatalog(String optionId, int value) {
        OptionCatalog.Option option = OptionCatalog.byId(optionId);
        if (option == null || option.kind() != OptionCatalog.Kind.STEPPED) {
            return value;
        }
        int clamped = UnifiedSettings.clamp(value, option.min(), option.max());
        int steps = Math.round((clamped - option.min()) / (float) option.step());
        return option.min() + steps * option.step();
    }
}
