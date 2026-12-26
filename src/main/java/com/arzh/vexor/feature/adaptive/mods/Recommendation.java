/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.List;
import java.util.Objects;

/** A preset resolved against a real pack + machine, ready to preview as a diff. */
public record Recommendation(
        Preset preset,
        VideoSettings settings,
        SettingsDiff diff,
        int packPressure,
        int hardwareScore,
        List<String> rationale,
        List<String> warnings) {

    /**
     * The previewed diff must land exactly on {@code settings}; a forged or
     * mismatched pair is rejected at construction, so what the player
     * confirmed is what {@link SettingsHistory#apply(Recommendation)} does.
     */
    public Recommendation {
        Objects.requireNonNull(preset, "preset");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(diff, "diff");
        if (!diff.to().equals(settings)) {
            throw new IllegalArgumentException("diff target does not match recommendation settings");
        }
        packPressure = Math.max(0, Math.min(100, packPressure));
        hardwareScore = Math.max(0, Math.min(100, hardwareScore));
        rationale = rationale == null ? List.of() : List.copyOf(rationale);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
