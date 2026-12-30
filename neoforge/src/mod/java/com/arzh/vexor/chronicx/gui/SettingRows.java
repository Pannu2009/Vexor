package com.arzh.vexor.chronicx.gui;

import com.arzh.chronicx.gui.SettingDescriptor;
import com.arzh.chronicx.gui.SettingsCatalog;
import com.arzh.chronicx.lanec.gui.SettingRow;

import java.util.ArrayList;
import java.util.List;

/**
 * Maps the chronicx settings catalog ({@code com.arzh.chronicx.gui}) onto
 * the lane-C screen rows ({@code com.arzh.chronicx.lanec.gui}) the
 * {@link com.arzh.chronicx.lanec.gui.ScreenModel} state machine consumes.
 * Pure mapping, no Minecraft types, so it stays unit-testable.
 *
 * <p>Category mapping: the screen model has no GENERAL tab, so a GENERAL
 * catalog entry (none exist today) is shown under PERFORMANCE rather than
 * being dropped from the screen. Kind mapping: BOOLEAN&rarr;TOGGLE,
 * INT_RANGE&rarr;SLIDER, ENUM&rarr;CYCLE.
 *
 * <p>Own code for ChronicX observe-mode integration (Vexor 26.20).
 */
public final class SettingRows {

    private SettingRows() { }

    public static List<SettingRow> fromCatalog() {
        List<SettingRow> rows = new ArrayList<>();
        for (SettingDescriptor d : SettingsCatalog.all()) {
            rows.add(fromDescriptor(d));
        }
        return List.copyOf(rows);
    }

    public static SettingRow fromDescriptor(SettingDescriptor d) {
        SettingRow.Category category = switch (d.category()) {
            case PERFORMANCE, GENERAL -> SettingRow.Category.PERFORMANCE;
            case QUALITY -> SettingRow.Category.QUALITY;
            case DEBUG -> SettingRow.Category.DEBUG;
        };
        SettingRow.Kind kind = switch (d.kind()) {
            case BOOLEAN -> SettingRow.Kind.TOGGLE;
            case INT_RANGE -> SettingRow.Kind.SLIDER;
            case ENUM -> SettingRow.Kind.CYCLE;
        };
        return new SettingRow(d.id(), category, kind, d.requiresRemesh());
    }
}
