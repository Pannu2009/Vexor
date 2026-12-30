package com.arzh.chronicx.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Metadata describing one editable setting for the settings screen.
 * Pure data: the screen layer renders a widget from this, the session
 * layer validates edits against it. No Minecraft types.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Implements the GUI half of ChronicX-SPEC.md section 9. Clean-room:
 * original design from the spec; no Sodium/Vexor GUI code consulted.
 */
public final class SettingDescriptor {

    public enum Category { GENERAL, PERFORMANCE, QUALITY, DEBUG }

    public enum Kind { BOOLEAN, INT_RANGE, ENUM }

    private final String id;
    private final Category category;
    private final Kind kind;
    private final int min;
    private final int max;
    private final List<String> enumValues;
    private final boolean requiresRemesh;

    private SettingDescriptor(String id, Category category, Kind kind,
                              int min, int max, List<String> enumValues,
                              boolean requiresRemesh) {
        this.id = Objects.requireNonNull(id, "id");
        this.category = Objects.requireNonNull(category, "category");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.min = min;
        this.max = max;
        this.enumValues = enumValues == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(enumValues));
        this.requiresRemesh = requiresRemesh;
    }

    public static SettingDescriptor bool(String id, Category category, boolean requiresRemesh) {
        return new SettingDescriptor(id, category, Kind.BOOLEAN, 0, 1, null, requiresRemesh);
    }

    public static SettingDescriptor intRange(String id, Category category,
                                             int min, int max, boolean requiresRemesh) {
        if (max < min) {
            throw new IllegalArgumentException("max < min for " + id);
        }
        return new SettingDescriptor(id, category, Kind.INT_RANGE, min, max, null, requiresRemesh);
    }

    public static SettingDescriptor enumeration(String id, Category category,
                                                List<String> values, boolean requiresRemesh) {
        if (values == null || values.isEmpty()) {
            throw new IllegalArgumentException("enum setting " + id + " needs values");
        }
        return new SettingDescriptor(id, category, Kind.ENUM, 0, values.size() - 1,
                values, requiresRemesh);
    }

    public String id() { return id; }
    public Category category() { return category; }
    public Kind kind() { return kind; }
    public int min() { return min; }
    public int max() { return max; }
    public List<String> enumValues() { return enumValues; }

    /** True when changing this setting alters mesh contents (spec section 9). */
    public boolean requiresRemesh() { return requiresRemesh; }

    /** Translation keys follow one convention so lang files stay predictable. */
    public String translationKey() { return "chronicx.options." + id; }
    public String tooltipKey() { return "chronicx.options." + id + ".tooltip"; }
}
