package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.screen.OptionCatalog;
import com.arzh.vexor.client.render.screen.QualityPreset;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The one VEXOR config document: renderer settings, every catalog option
 * value, and the gameplay-throttle switches, in a single schema owned here.
 *
 * <p>Throttle switches are opt-in and default off. They live outside the
 * option catalog on purpose: presets write catalog ids only, so no preset
 * can ever enable a gameplay-changing throttle (enforced again in
 * {@link SettingsBinding#applyPreset}).
 */
public final class HostConfig {

    public static final int SCHEMA_VERSION = 1;

    private final VexorSettings renderer = new VexorSettings();
    private final Map<String, Boolean> toggles = new LinkedHashMap<>();
    private final Map<String, Integer> stepped = new LinkedHashMap<>();
    private final Map<String, Integer> choices = new LinkedHashMap<>();
    private final Map<String, String> unknownKeys = new LinkedHashMap<>();

    // Gameplay-changing throttles: opt-in, default off, never in presets.
    private boolean throttleEntityTicks;
    private boolean throttleBlockEntityTicks;
    private boolean skipDistantEntityRender;

    private QualityPreset preset = QualityPreset.BALANCED;

    public HostConfig() {
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            switch (option.kind()) {
                case TOGGLE -> toggles.put(option.id(), option.defaultToggle());
                case STEPPED -> stepped.put(option.id(), option.defaultStepped());
                case CHOICE -> choices.put(option.id(), option.defaultChoice());
            }
        }
        syncRendererFromCatalog();
    }

    public VexorSettings renderer() {
        return renderer;
    }

    public QualityPreset preset() {
        return preset;
    }

    void setPreset(QualityPreset preset) {
        this.preset = Objects.requireNonNull(preset, "preset");
        renderer.preset = switch (preset) {
            case FASTEST -> VexorSettings.QualityPreset.FASTEST;
            case BALANCED -> VexorSettings.QualityPreset.BALANCED;
            case BEST_VIDEO -> VexorSettings.QualityPreset.BEST_VIDEO;
        };
    }

    public boolean throttleEntityTicks() {
        return throttleEntityTicks;
    }

    public boolean throttleBlockEntityTicks() {
        return throttleBlockEntityTicks;
    }

    public boolean skipDistantEntityRender() {
        return skipDistantEntityRender;
    }

    public void setThrottleEntityTicks(boolean value) {
        throttleEntityTicks = value;
    }

    public void setThrottleBlockEntityTicks(boolean value) {
        throttleBlockEntityTicks = value;
    }

    public void setSkipDistantEntityRender(boolean value) {
        skipDistantEntityRender = value;
    }

    /** Snapshot of throttle switches, for preset-safety assertions. */
    public boolean[] throttleSnapshot() {
        return new boolean[]{throttleEntityTicks, throttleBlockEntityTicks,
                skipDistantEntityRender};
    }

    boolean toggle(String id) {
        return toggles.getOrDefault(id, false);
    }

    void putToggle(String id, boolean value) {
        if (toggles.containsKey(id)) {
            toggles.put(id, value);
            syncRendererFromCatalog();
        }
    }

    int steppedValue(String id) {
        return stepped.getOrDefault(id, 0);
    }

    void putStepped(String id, int value) {
        OptionCatalog.Option option = OptionCatalog.byId(id);
        if (option != null && option.kind() == OptionCatalog.Kind.STEPPED) {
            int clamped = Math.max(option.min(), Math.min(option.max(), value));
            stepped.put(id, clamped);
            syncRendererFromCatalog();
        }
    }

    int choice(String id) {
        return choices.getOrDefault(id, 0);
    }

    void putChoice(String id, int value) {
        OptionCatalog.Option option = OptionCatalog.byId(id);
        if (option != null && option.kind() == OptionCatalog.Kind.CHOICE) {
            int clamped = Math.max(0, Math.min(option.choices().size() - 1, value));
            choices.put(id, clamped);
        }
    }

    Map<String, Boolean> toggles() {
        return toggles;
    }

    Map<String, Integer> stepped() {
        return stepped;
    }

    Map<String, Integer> choices() {
        return choices;
    }

    Map<String, String> unknownKeys() {
        return unknownKeys;
    }

    /** Catalog values that mirror renderer fields stay in lock-step. */
    private void syncRendererFromCatalog() {
        renderer.renderDistanceSections = steppedValue("render_distance");
        renderer.smoothLighting = toggle("smooth_lighting");
        renderer.perfOverlay = toggle("perf_overlay");
        renderer.bakeThreads = steppedValue("bake_workers");
        renderer.sanitise();
    }

    /** Clamp everything after a load; never throws. */
    public void sanitise() {
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            switch (option.kind()) {
                case TOGGLE -> toggles.putIfAbsent(option.id(), option.defaultToggle());
                case STEPPED -> putStepped(option.id(),
                        stepped.getOrDefault(option.id(), option.defaultStepped()));
                case CHOICE -> putChoice(option.id(),
                        choices.getOrDefault(option.id(), option.defaultChoice()));
            }
        }
        if (preset == null) {
            preset = QualityPreset.BALANCED;
        }
        syncRendererFromCatalog();
    }
}
