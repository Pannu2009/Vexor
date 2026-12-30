package com.arzh.vexor.swiftdraw.compat;

import java.util.List;
import java.util.Set;

/**
 * Core shaders whose draws must not be merged into batches (text and
 * translucent entity rendering need their own state handling).
 */
public final class CoreShaderBlacklist {

    private static final List<String> NAMES = List.of(
        "position_color",
        "position_tex",
        "position_tex_color",
        "rendertype_text",
        "rendertype_text_background",
        "rendertype_text_background_see_through",
        "rendertype_text_intensity",
        "rendertype_text_intensity_see_through",
        "rendertype_text_see_through",
        "rendertype_entity_translucent_cull",
        "rendertype_item_entity_translucent_cull"
    );
    private static final Set<String> LOOKUP = Set.copyOf(NAMES);

    private CoreShaderBlacklist() {
    }

    public static boolean isBlacklisted(String name) {
        return LOOKUP.contains(name);
    }

    public static List<String> getBlacklist() {
        return NAMES;
    }
}
