package com.arzh.vexor.swiftdraw.feature.core;

import java.util.List;

/**
 * Mutable snapshot of the toggles that may be flipped while the game is
 * running (hardware/mod conflict handling). The on-disk config is never
 * changed through this object.
 */
public class SwiftDrawRuntimeConfig {

    public boolean hud_batching;
    public boolean font_atlas_resizing;
    public boolean fast_buffer_upload;
    public boolean experimental_screen_batching;

    public SwiftDrawRuntimeConfig(SwiftDrawConfig config) {
        this.hud_batching = config.hud_batching;
        this.font_atlas_resizing = config.font_atlas_resizing;
        this.fast_buffer_upload = config.fast_buffer_upload;
        this.experimental_screen_batching = config.experimental_screen_batching;
    }

    public static final List<String> KEYS = List.of(
        "hud_batching", "font_atlas_resizing", "fast_buffer_upload",
        "experimental_screen_batching");

    /** Value of a key, or {@code null} when the key is not a runtime toggle. */
    public Boolean lookup(String key) {
        return switch (key) {
            case "hud_batching" -> hud_batching;
            case "font_atlas_resizing" -> font_atlas_resizing;
            case "fast_buffer_upload" -> fast_buffer_upload;
            case "experimental_screen_batching" -> experimental_screen_batching;
            default -> null;
        };
    }
}
