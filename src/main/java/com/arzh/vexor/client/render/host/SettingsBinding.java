package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.host.settings.ScreenAdapter;
import com.arzh.vexor.client.render.screen.SettingsAccess;

import java.util.Arrays;
import java.util.Objects;

/**
 * Compatibility shim: the screen's {@link SettingsAccess} contract over
 * {@link HostConfig}, which is itself a shim over the one schema
 * ({@code UnifiedSettings}). All id mapping, clamping and preset-label
 * bookkeeping is {@link ScreenAdapter}'s; this class adds only the
 * preset-safety assertion the old host stack was built around.
 *
 * <p>New code should use {@code ScreenAdapter} over {@code
 * UnifiedSettings} directly. This class can be deleted once its callers
 * migrate. {@link #applyPreset} takes the one surviving preset enum
 * ({@code VexorSettings.QualityPreset}); the duplicate {@code
 * screen.QualityPreset} it used to import does not exist in the merged
 * tree.
 */
public final class SettingsBinding implements SettingsAccess {

    private final HostConfig config;

    public SettingsBinding(HostConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public HostConfig config() {
        return config;
    }

    @Override
    public boolean getToggle(String optionId) {
        return config.toggle(optionId);
    }

    @Override
    public void setToggle(String optionId, boolean value) {
        config.putToggle(optionId, value);
    }

    @Override
    public int getStepped(String optionId) {
        return config.steppedValue(optionId);
    }

    @Override
    public void setStepped(String optionId, int value) {
        config.putStepped(optionId, value);
    }

    @Override
    public int getChoice(String optionId) {
        return config.choice(optionId);
    }

    @Override
    public void setChoice(String optionId, int choiceIndex) {
        config.putChoice(optionId, choiceIndex);
    }

    /**
     * Apply a quality preset (Fastest / Balanced / Best Video) as the
     * full schema bundle. Returns false if the gameplay throttles are
     * not bit-identical afterwards — structurally impossible, since
     * presets never touch feature gates, but the check keeps the rule
     * enforced rather than conventional, as the old stack intended.
     *
     * <p>Note the reconciled FASTEST sight cap is 2048 (derived from
     * the r=6 sphere), not the old host stack's hand-set 4096 which
     * belonged to the abandoned r=8 bundle.
     */
    public boolean applyPreset(QualityPreset preset) {
        Objects.requireNonNull(preset, "preset");
        boolean[] throttlesBefore = config.throttleSnapshot();
        config.catalogAccess().applyPreset(preset);
        config.sanitise();
        return Arrays.equals(throttlesBefore, config.throttleSnapshot());
    }
}
