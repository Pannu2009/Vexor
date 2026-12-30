package com.arzh.chronicx.gui;

import com.arzh.chronicx.config.ChronicConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The fixed list of settings the screen shows, in display order.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Mirrors the minimum surface in ChronicX-SPEC.md section 9. Settings that
 * vanilla already exposes (render distance, mipmaps, anisotropy, VSync)
 * are deliberately absent: ChronicX reads those, it does not duplicate
 * them. Clean-room: original list from the spec.
 */
public final class SettingsCatalog {

    public static final String WORKER_THREADS = "worker_threads";
    public static final String OCCLUSION_CULLING = "occlusion_culling";
    public static final String TRANSLUCENT_SORTING = "translucent_sorting";
    public static final String UPLOAD_BUDGET_MS = "upload_budget_ms";
    public static final String CHUNK_UPDATE_SPEED = "chunk_update_speed";
    public static final String SMOOTH_LIGHTING = "smooth_lighting";
    public static final String LEAVES = "leaves";
    public static final String DEBUG_OVERLAY = "debug_overlay";

    private static final List<SettingDescriptor> ALL = build();

    private SettingsCatalog() { }

    private static List<SettingDescriptor> build() {
        List<SettingDescriptor> list = new ArrayList<SettingDescriptor>();
        list.add(SettingDescriptor.intRange(WORKER_THREADS,
                SettingDescriptor.Category.PERFORMANCE,
                ChronicConfig.MIN_WORKER_THREADS, ChronicConfig.MAX_WORKER_THREADS, false));
        list.add(SettingDescriptor.bool(OCCLUSION_CULLING,
                SettingDescriptor.Category.PERFORMANCE, false));
        list.add(SettingDescriptor.enumeration(TRANSLUCENT_SORTING,
                SettingDescriptor.Category.QUALITY,
                enumNames(ChronicConfig.TranslucentSorting.values()), false));
        list.add(SettingDescriptor.intRange(UPLOAD_BUDGET_MS,
                SettingDescriptor.Category.PERFORMANCE,
                ChronicConfig.MIN_UPLOAD_BUDGET_MS, ChronicConfig.MAX_UPLOAD_BUDGET_MS, false));
        list.add(SettingDescriptor.intRange(CHUNK_UPDATE_SPEED,
                SettingDescriptor.Category.PERFORMANCE,
                ChronicConfig.MIN_UPDATE_SPEED, ChronicConfig.MAX_UPDATE_SPEED, false));
        list.add(SettingDescriptor.enumeration(SMOOTH_LIGHTING,
                SettingDescriptor.Category.QUALITY,
                enumNames(ChronicConfig.SmoothLightingMode.values()), true));
        list.add(SettingDescriptor.enumeration(LEAVES,
                SettingDescriptor.Category.QUALITY,
                enumNames(ChronicConfig.LeavesMode.values()), true));
        list.add(SettingDescriptor.bool(DEBUG_OVERLAY,
                SettingDescriptor.Category.DEBUG, false));
        return Collections.unmodifiableList(list);
    }

    private static List<String> enumNames(Enum<?>[] values) {
        List<String> names = new ArrayList<String>(values.length);
        for (Enum<?> v : values) {
            names.add(v.name());
        }
        return names;
    }

    public static List<SettingDescriptor> all() {
        return ALL;
    }

    public static SettingDescriptor byId(String id) {
        for (SettingDescriptor d : ALL) {
            if (d.id().equals(id)) {
                return d;
            }
        }
        return null;
    }

    public static List<SettingDescriptor> byCategory(SettingDescriptor.Category category) {
        List<SettingDescriptor> out = new ArrayList<SettingDescriptor>();
        for (SettingDescriptor d : ALL) {
            if (d.category() == category) {
                out.add(d);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Case-insensitive substring search over setting id and category name,
     * for the screen's search box. Empty query returns everything.
     * Underscores in ids match spaces in the query ("worker threads"
     * finds {@code worker_threads}).
     */
    public static List<SettingDescriptor> search(String query) {
        if (query == null || query.trim().isEmpty()) {
            return ALL;
        }
        String q = query.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        List<SettingDescriptor> out = new ArrayList<SettingDescriptor>();
        for (SettingDescriptor d : ALL) {
            if (d.id().contains(q)
                    || d.category().name().toLowerCase(Locale.ROOT).contains(q)) {
                out.add(d);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** Categories that actually have settings, in enum order, for tab headers. */
    public static List<SettingDescriptor.Category> usedCategories() {
        List<SettingDescriptor.Category> out = new ArrayList<SettingDescriptor.Category>();
        for (SettingDescriptor.Category c : SettingDescriptor.Category.values()) {
            if (!byCategory(c).isEmpty()) {
                out.add(c);
            }
        }
        return Collections.unmodifiableList(out);
    }

    static List<String> ids() {
        return Arrays.asList(WORKER_THREADS, OCCLUSION_CULLING, TRANSLUCENT_SORTING,
                UPLOAD_BUDGET_MS, CHUNK_UPDATE_SPEED, SMOOTH_LIGHTING, LEAVES, DEBUG_OVERLAY);
    }
}
