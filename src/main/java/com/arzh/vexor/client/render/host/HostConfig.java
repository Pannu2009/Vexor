package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.host.settings.FeatureArea;
import com.arzh.vexor.client.render.host.settings.ScreenAdapter;
import com.arzh.vexor.client.render.host.settings.UnifiedSettings;

import java.util.Map;
import java.util.Objects;

/**
 * Compatibility shim over the one config schema ({@link UnifiedSettings}).
 *
 * <p>Lane-1 merge resolution: the tree had two rival config stacks —
 * this class (catalog maps + embedded {@code VexorSettings} + throttles,
 * persisted by {@code ConfigStore}) and {@code host.settings}
 * ({@code UnifiedSettings} + {@code SettingsStore} + {@code ScreenAdapter},
 * the stack the platform entrypoint actually uses). Two stacks meant two
 * preset bundles, two defaults, two files. This shim keeps the public
 * API existing host callers use ({@code RenderPipeline}, {@code
 * OverlayGate}, tests) but holds NO settings state of its own: every
 * value lives in the wrapped {@link UnifiedSettings}. New code should
 * use {@code UnifiedSettings} directly; this class can be deleted once
 * its callers migrate.
 *
 * <p>What the old stack contributed and is preserved here: gameplay
 * throttles are opt-in, default off, and presets can never enable them
 * (now structural — throttles are {@link FeatureArea} gates and
 * {@code applyPreset} never touches gates).
 *
 * <p>API change forced by the merge: {@link #preset()} now returns the
 * one surviving preset enum, {@code VexorSettings.QualityPreset}. The
 * {@code screen.QualityPreset} this class used to import was a duplicate
 * skipped during the unified overlay, so the old signature could not
 * compile in the merged tree at all.
 */
public final class HostConfig {

    /** Kept for source compatibility; the file format version now lives
     *  in {@code SettingsStore} (written as {@code version=2}). */
    public static final int SCHEMA_VERSION = 2;

    private final UnifiedSettings settings;
    private final ScreenAdapter catalogAccess;
    private final VexorSettings rendererView = new VexorSettings();

    public HostConfig() {
        this(new UnifiedSettings());
    }

    public HostConfig(UnifiedSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.catalogAccess = new ScreenAdapter(settings);
    }

    /** The one schema behind this shim. */
    public UnifiedSettings settings() {
        return settings;
    }

    /** Catalog-id access over the schema (screen contract). */
    ScreenAdapter catalogAccess() {
        return catalogAccess;
    }

    /**
     * Derived renderer view, refreshed from the schema on every call so
     * it can never drift from it. Callers must not treat writes to the
     * returned object as config edits; edit {@link #settings()} instead.
     */
    public VexorSettings renderer() {
        settings.applyTo(rendererView);
        return rendererView;
    }

    public QualityPreset preset() {
        return settings.preset;
    }

    void setPreset(QualityPreset preset) {
        settings.preset = Objects.requireNonNull(preset, "preset");
        settings.refreshPresetLabel();
    }

    // Gameplay throttles: opt-in, default off, never in presets.
    // Backed by FeatureArea gates in the one schema.

    public boolean throttleEntityTicks() {
        return settings.throttleEntityTicks();
    }

    public boolean throttleBlockEntityTicks() {
        return settings.throttleBlockEntityTicks();
    }

    public boolean skipDistantEntityRender() {
        return settings.skipDistantEntityRender();
    }

    public void setThrottleEntityTicks(boolean value) {
        settings.setGate(FeatureArea.ENTITY_TICK_SKIP, value);
    }

    public void setThrottleBlockEntityTicks(boolean value) {
        settings.setGate(FeatureArea.BLOCK_ENTITY_TICK_SKIP, value);
    }

    public void setSkipDistantEntityRender(boolean value) {
        settings.setGate(FeatureArea.ENTITY_DISTANCE_CAP, value);
    }

    /** Snapshot of throttle switches, for preset-safety assertions. */
    public boolean[] throttleSnapshot() {
        return new boolean[]{throttleEntityTicks(), throttleBlockEntityTicks(),
                skipDistantEntityRender()};
    }

    boolean toggle(String id) {
        return catalogAccess.getToggle(id);
    }

    void putToggle(String id, boolean value) {
        catalogAccess.setToggle(id, value);
    }

    int steppedValue(String id) {
        return catalogAccess.getStepped(id);
    }

    void putStepped(String id, int value) {
        catalogAccess.setStepped(id, value);
    }

    int choice(String id) {
        return catalogAccess.getChoice(id);
    }

    void putChoice(String id, int value) {
        catalogAccess.setChoice(id, value);
    }

    /** Unknown config keys, preserved across load/save by the store. */
    Map<String, String> unknownKeys() {
        return settings.unknownKeys;
    }

    /** Clamp everything after a load; never throws. */
    public void sanitise() {
        settings.sanitise();
    }
}
