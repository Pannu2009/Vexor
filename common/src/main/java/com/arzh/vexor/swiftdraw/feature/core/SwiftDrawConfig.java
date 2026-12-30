package com.arzh.vexor.swiftdraw.feature.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.List;
import java.util.Map;

/**
 * User config. Every toggle is a public boolean field (the mixin lane
 * reads them directly); the key table below drives TOML load/save, the
 * legacy JSON migration and the public config API, so the three can
 * never drift apart.
 */
public class SwiftDrawConfig {

    // Regular
    public boolean font_atlas_resizing = true;
    public boolean map_atlas_generation = true;
    public boolean hud_batching = true;
    public boolean fast_text_lookup = true;
    public boolean fast_buffer_upload = true;

    // Cosmetic only
    public boolean dont_add_info_into_debug_hud = false;

    // Experimental
    public boolean experimental_disable_error_checking = false;
    public boolean experimental_disable_resource_pack_conflict_handling = false;
    public boolean experimental_sign_text_buffering = false;
    public boolean experimental_screen_batching = false;

    // Debug only
    public boolean debug_only_and_not_recommended_disable_universal_batching = false;
    public boolean debug_only_and_not_recommended_disable_mod_conflict_handling = false;
    public boolean debug_only_and_not_recommended_disable_hardware_conflict_handling = false;
    public boolean debug_only_print_additional_error_information = false;
    public boolean debug_only_use_last_usage_for_batch_ordering = false;
    public boolean debug_only_detailed_memory_leak_detection = false;

    private record Section(String header, List<String> keys) {
    }

    private static final List<Section> SECTIONS = List.of(
        new Section("Regular config values", List.of(
            "font_atlas_resizing", "map_atlas_generation", "hud_batching",
            "fast_text_lookup", "fast_buffer_upload")),
        new Section("Cosmetic only config values (does not optimize anything)", List.of(
            "dont_add_info_into_debug_hud")),
        new Section("Experimental config values (rendering glitches may occur)", List.of(
            "experimental_disable_error_checking",
            "experimental_disable_resource_pack_conflict_handling",
            "experimental_sign_text_buffering", "experimental_screen_batching")),
        new Section("Debug only config values (do not touch)", List.of(
            "debug_only_and_not_recommended_disable_universal_batching",
            "debug_only_and_not_recommended_disable_mod_conflict_handling",
            "debug_only_and_not_recommended_disable_hardware_conflict_handling",
            "debug_only_print_additional_error_information",
            "debug_only_use_last_usage_for_batch_ordering",
            "debug_only_detailed_memory_leak_detection"))
    );

    /** All config keys, in file order. */
    public static final List<String> KEYS = SECTIONS.stream()
        .flatMap(section -> section.keys().stream()).toList();

    /** Value of a key, or {@code null} when the key is unknown. */
    public Boolean lookup(String key) {
        return switch (key) {
            case "font_atlas_resizing" -> font_atlas_resizing;
            case "map_atlas_generation" -> map_atlas_generation;
            case "hud_batching" -> hud_batching;
            case "fast_text_lookup" -> fast_text_lookup;
            case "fast_buffer_upload" -> fast_buffer_upload;
            case "dont_add_info_into_debug_hud" -> dont_add_info_into_debug_hud;
            case "experimental_disable_error_checking" -> experimental_disable_error_checking;
            case "experimental_disable_resource_pack_conflict_handling" -> experimental_disable_resource_pack_conflict_handling;
            case "experimental_sign_text_buffering" -> experimental_sign_text_buffering;
            case "experimental_screen_batching" -> experimental_screen_batching;
            case "debug_only_and_not_recommended_disable_universal_batching" -> debug_only_and_not_recommended_disable_universal_batching;
            case "debug_only_and_not_recommended_disable_mod_conflict_handling" -> debug_only_and_not_recommended_disable_mod_conflict_handling;
            case "debug_only_and_not_recommended_disable_hardware_conflict_handling" -> debug_only_and_not_recommended_disable_hardware_conflict_handling;
            case "debug_only_print_additional_error_information" -> debug_only_print_additional_error_information;
            case "debug_only_use_last_usage_for_batch_ordering" -> debug_only_use_last_usage_for_batch_ordering;
            case "debug_only_detailed_memory_leak_detection" -> debug_only_detailed_memory_leak_detection;
            default -> null;
        };
    }

    /** Sets a key; unknown keys are ignored. Returns whether the key exists. */
    public boolean assign(String key, boolean value) {
        switch (key) {
            case "font_atlas_resizing" -> font_atlas_resizing = value;
            case "map_atlas_generation" -> map_atlas_generation = value;
            case "hud_batching" -> hud_batching = value;
            case "fast_text_lookup" -> fast_text_lookup = value;
            case "fast_buffer_upload" -> fast_buffer_upload = value;
            case "dont_add_info_into_debug_hud" -> dont_add_info_into_debug_hud = value;
            case "experimental_disable_error_checking" -> experimental_disable_error_checking = value;
            case "experimental_disable_resource_pack_conflict_handling" -> experimental_disable_resource_pack_conflict_handling = value;
            case "experimental_sign_text_buffering" -> experimental_sign_text_buffering = value;
            case "experimental_screen_batching" -> experimental_screen_batching = value;
            case "debug_only_and_not_recommended_disable_universal_batching" -> debug_only_and_not_recommended_disable_universal_batching = value;
            case "debug_only_and_not_recommended_disable_mod_conflict_handling" -> debug_only_and_not_recommended_disable_mod_conflict_handling = value;
            case "debug_only_and_not_recommended_disable_hardware_conflict_handling" -> debug_only_and_not_recommended_disable_hardware_conflict_handling = value;
            case "debug_only_print_additional_error_information" -> debug_only_print_additional_error_information = value;
            case "debug_only_use_last_usage_for_batch_ordering" -> debug_only_use_last_usage_for_batch_ordering = value;
            case "debug_only_detailed_memory_leak_detection" -> debug_only_detailed_memory_leak_detection = value;
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Canonical TOML form: section comments, one {@code key = bool} per line. */
    public String toToml() {
        StringBuilder out = new StringBuilder();
        for (Section section : SECTIONS) {
            out.append("# ----- ").append(section.header()).append(" -----\n");
            for (String key : section.keys()) {
                out.append(key).append(" = ").append(lookup(key)).append('\n');
            }
            out.append('\n');
        }
        return out.toString();
    }

    /**
     * Parses flat {@code key = true|false} lines. Comments, blank lines,
     * unknown keys and malformed values are ignored (defaults kept), so a
     * hand-edited file can never break startup.
     */
    public static SwiftDrawConfig fromToml(String text) {
        SwiftDrawConfig config = new SwiftDrawConfig();
        for (String rawLine : text.lines().toList()) {
            String line = rawLine.trim();
            int comment = line.indexOf('#');
            if (comment >= 0) {
                line = line.substring(0, comment).trim();
            }
            int equals = line.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            String key = line.substring(0, equals).trim();
            String value = line.substring(equals + 1).trim();
            if (value.equals("true") || value.equals("false")) {
                config.assign(key, Boolean.parseBoolean(value));
            }
        }
        return config;
    }

    /** Reads the previous JSON config format (same keys) for migration. */
    public static SwiftDrawConfig fromLegacyJson(String text) {
        SwiftDrawConfig config = new SwiftDrawConfig();
        JsonElement parsed = JsonParser.parseString(text);
        if (parsed != null && parsed.isJsonObject()) {
            JsonObject object = parsed.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                JsonElement value = entry.getValue();
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                    config.assign(entry.getKey(), value.getAsBoolean());
                }
            }
        }
        return config;
    }
}
