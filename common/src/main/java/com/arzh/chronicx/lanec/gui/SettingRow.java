package com.arzh.chronicx.lanec.gui;

import java.util.Objects;

/** One row of the settings screen, as data. Rendering is the host's job. */
public record SettingRow(String id, Category category, Kind kind, boolean requiresRemesh) {
    public enum Category { PERFORMANCE, QUALITY, DEBUG }
    public enum Kind { TOGGLE, SLIDER, CYCLE }
    public SettingRow {
        Objects.requireNonNull(id); Objects.requireNonNull(category); Objects.requireNonNull(kind);
        if (id.isBlank()) throw new IllegalArgumentException("blank id");
    }
    public String labelKey() { return "chronicx.options." + id; }
    public String tooltipKey() { return labelKey() + ".tooltip"; }
}
