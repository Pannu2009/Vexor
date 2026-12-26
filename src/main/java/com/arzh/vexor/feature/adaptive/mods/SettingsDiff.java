/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Field-by-field difference between two settings snapshots.
 * Shown to the player <em>before</em> anything is applied, and reversible:
 * {@link #apply()} yields the target, {@link #revert()} the original.
 */
public record SettingsDiff(VideoSettings from, VideoSettings to, List<FieldChange> changes) {

    public record FieldChange(String field, String oldValue, String newValue) {
        public FieldChange {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(oldValue, "oldValue");
            Objects.requireNonNull(newValue, "newValue");
        }
        public String describe() { return field + ": " + oldValue + " -> " + newValue; }
    }

    /**
     * A diff cannot lie: {@code changes} must be exactly the field-by-field
     * difference between {@code from} and {@code to}, or construction fails.
     * Use {@link #between} to build one.
     */
    public SettingsDiff {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        changes = changes == null ? List.of() : List.copyOf(changes);
        if (!changes.equals(computeChanges(from, to))) {
            throw new IllegalArgumentException(
                    "changes do not match the difference between from and to; use SettingsDiff.between");
        }
    }

    public static SettingsDiff between(VideoSettings from, VideoSettings to) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return new SettingsDiff(from, to, computeChanges(from, to));
    }

    private static List<FieldChange> computeChanges(VideoSettings from, VideoSettings to) {
        List<FieldChange> out = new ArrayList<>();
        add(out, "renderDistance", from.renderDistance(), to.renderDistance());
        add(out, "simulationDistance", from.simulationDistance(), to.simulationDistance());
        add(out, "entityDistancePercent", from.entityDistancePercent(), to.entityDistancePercent());
        add(out, "maxFps", from.maxFps(), to.maxFps());
        add(out, "mipmapLevels", from.mipmapLevels(), to.mipmapLevels());
        add(out, "biomeBlendRadius", from.biomeBlendRadius(), to.biomeBlendRadius());
        add(out, "graphics", from.graphics(), to.graphics());
        add(out, "particles", from.particles(), to.particles());
        add(out, "clouds", from.clouds(), to.clouds());
        add(out, "smoothLighting", from.smoothLighting(), to.smoothLighting());
        add(out, "vsync", from.vsync(), to.vsync());
        add(out, "entityShadows", from.entityShadows(), to.entityShadows());
        return List.copyOf(out);
    }

    private static void add(List<FieldChange> out, String field, Object oldV, Object newV) {
        if (!Objects.equals(oldV, newV)) {
            out.add(new FieldChange(field, String.valueOf(oldV), String.valueOf(newV)));
        }
    }

    public boolean isEmpty() { return changes.isEmpty(); }

    public VideoSettings apply() { return to; }
    public VideoSettings revert() { return from; }

    /** One human-readable line per change, in stable field order. */
    public List<String> describe() {
        return changes.stream().map(FieldChange::describe).toList();
    }
}
