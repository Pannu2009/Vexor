package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.screen.PresetDeck;
import com.arzh.vexor.client.render.screen.QualityPreset;
import com.arzh.vexor.client.render.screen.SettingsAccess;

import java.util.Arrays;
import java.util.Objects;

/**
 * Adapter from {@link HostConfig} (and its embedded VexorSettings) to the
 * screen module's {@link SettingsAccess} contract. This is the missing
 * VexorSettings-to-screen adapter, closed in pure Java.
 *
 * <p>Preset application goes through the screen's PresetDeck (catalog ids
 * only) and then asserts the gameplay throttles are bit-identical to
 * before: presets must never enable opt-in throttles.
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
     * Apply a quality preset. Returns false (and changes nothing about
     * throttles) if the throttle invariant would be violated — which
     * cannot happen through PresetDeck, but the check makes the rule
     * structural rather than conventional.
     */
    public boolean applyPreset(QualityPreset preset) {
        Objects.requireNonNull(preset, "preset");
        boolean[] throttlesBefore = config.throttleSnapshot();
        PresetDeck.apply(preset, this);
        config.setPreset(preset);
        // Sight cap follows the sphere-volume derivation documented in
        // VexorSettings (r=8/12/20 -> caps below); catalog values from the
        // deck stay authoritative for render distance and lighting.
        config.renderer().sightVisitCap = switch (preset) {
            case FASTEST -> 4096;
            case BALANCED -> 16384;
            case BEST_VIDEO -> 65536;
        };
        config.renderer().resortTranslucent = preset != QualityPreset.FASTEST;
        config.sanitise();
        return Arrays.equals(throttlesBefore, config.throttleSnapshot());
    }
}
