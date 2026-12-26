package com.arzh.vexor.client.render.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The settings catalogue: categories and options as plain data.
 *
 * <p>Labels live in {@code assets/vexor/lang/en_us.json} under
 * {@code vexor.screen.*}; the catalog only carries ids and value shapes.
 * Ranges come from Minecraft's own limits (render distance is a chunk
 * radius; biome blend is a block radius) or from first principles noted
 * per option.
 */
public final class OptionCatalog {

    public enum Kind { TOGGLE, STEPPED, CHOICE }

    /** A sidebar category. {@code labelKey} is a lang key. */
    public record Category(String id, String labelKey) {}

    /**
     * One option. Only the fields matching {@code kind} are meaningful:
     * TOGGLE uses {@code defaultToggle}; STEPPED uses min/max/step/
     * defaultStepped; CHOICE uses {@code choices} (lang keys) and
     * {@code defaultChoice}.
     */
    public record Option(String id, String categoryId, Kind kind, String labelKey,
                         boolean defaultToggle, int min, int max, int step,
                         int defaultStepped, List<String> choices, int defaultChoice) {

        static Option toggle(String id, String categoryId, boolean def) {
            return new Option(id, categoryId, Kind.TOGGLE, "vexor.screen.option." + id,
                    def, 0, 0, 1, 0, List.of(), 0);
        }

        static Option stepped(String id, String categoryId, int min, int max, int step, int def) {
            return new Option(id, categoryId, Kind.STEPPED, "vexor.screen.option." + id,
                    false, min, max, step, def, List.of(), 0);
        }

        static Option choice(String id, String categoryId, List<String> choices, int def) {
            return new Option(id, categoryId, Kind.CHOICE, "vexor.screen.option." + id,
                    false, 0, 0, 1, 0, List.copyOf(choices), def);
        }
    }

    private static final List<Category> CATEGORIES = List.of(
            new Category("world", "vexor.screen.category.world"),
            new Category("lighting", "vexor.screen.category.lighting"),
            new Category("effects", "vexor.screen.category.effects"),
            new Category("performance", "vexor.screen.category.performance"),
            new Category("interface", "vexor.screen.category.interface"));

    private static final List<Option> OPTIONS = buildOptions();

    private OptionCatalog() {}

    private static List<Option> buildOptions() {
        List<Option> list = new ArrayList<>();
        // World: chunk radius drives section count quadratically, so the
        // slider steps by 1 chunk and caps at 32 (a 65x65 chunk square is
        // already ~4k columns; beyond that memory dominates).
        list.add(Option.stepped("render_distance", "world", 2, 32, 1, 12));
        list.add(Option.stepped("simulation_distance", "world", 2, 32, 1, 10));
        // Biome blend radius in blocks; 0 = hard borders, 7 = widest blend
        // the vanilla colour sampler supports.
        list.add(Option.stepped("biome_blend", "world", 0, 7, 1, 2));
        // Defaults are the BALANCED bundle in every field, so a fresh
        // install shows values a named preset actually produces
        // (clouds flat / particles reduced, not volumetric / all).
        list.add(Option.choice("clouds", "world",
                List.of("vexor.screen.choice.off", "vexor.screen.choice.flat",
                        "vexor.screen.choice.volumetric"), 1));
        list.add(Option.toggle("fancy_leaves", "world", true));

        list.add(Option.toggle("smooth_lighting", "lighting", true));
        list.add(Option.toggle("entity_shadows", "lighting", true));
        // Mipmap levels: each level quarters texture memory of the previous;
        // 4 is the point of diminishing returns for 16px textures.
        list.add(Option.stepped("mipmap_levels", "lighting", 0, 4, 1, 4));

        list.add(Option.choice("particles", "effects",
                List.of("vexor.screen.choice.minimal", "vexor.screen.choice.reduced",
                        "vexor.screen.choice.all"), 1));
        list.add(Option.toggle("weather_effects", "effects", true));
        list.add(Option.toggle("vignette", "effects", true));

        // Frame cap: 0 means uncapped in our binding contract; steps of 10
        // up to 260 cover common refresh rates (60/120/144/240) closely.
        list.add(Option.stepped("frame_cap", "performance", 0, 260, 10, 0));
        list.add(Option.toggle("vsync", "performance", false));
        list.add(Option.toggle("occlusion_culling", "performance", true));
        // Bake workers: 0 = auto (cores-1, decided by the bake part).
        list.add(Option.stepped("bake_workers", "performance", 0, 16, 1, 0));

        list.add(Option.toggle("perf_overlay", "interface", false));
        // GUI scale 0 = auto, matching the vanilla convention.
        list.add(Option.stepped("gui_scale", "interface", 0, 4, 1, 0));
        return List.copyOf(list);
    }

    public static List<Category> categories() {
        return CATEGORIES;
    }

    public static List<Option> all() {
        return OPTIONS;
    }

    public static Option byId(String id) {
        for (Option option : OPTIONS) {
            if (option.id().equals(id)) {
                return option;
            }
        }
        return null;
    }

    public static List<Option> inCategory(String categoryId) {
        List<Option> result = new ArrayList<>();
        for (Option option : OPTIONS) {
            if (option.categoryId().equals(categoryId)) {
                result.add(option);
            }
        }
        return result;
    }

    // Plain-English aliases so the words on the row label find the row:
    // "performance overlay" / "fps" must find perf_overlay, whose id
    // alone matches neither. Kept in the catalog (pure Java) instead of
    // reading localised labels, so search stays testable off-game.
    private static final java.util.Map<String, String> SEARCH_ALIASES = java.util.Map.of(
            "perf_overlay", "performance overlay fps cpu ram frame rate",
            "frame_cap", "fps limit frame rate cap",
            "bake_workers", "meshing worker threads chunk building",
            "fancy_leaves", "see through leaves transparent",
            "gui_scale", "interface scale hud size",
            "render_distance", "chunk distance view distance",
            "simulation_distance", "tick distance entity distance",
            "occlusion_culling", "hidden chunk culling");

    /**
     * Search across every category: case-insensitive substring over the
     * option id (underscores read as spaces), its category id, and its
     * alias words, so "render dist", "render_distance" and
     * "performance overlay" all match before localisation is involved.
     */
    public static List<Option> search(String query) {
        String needle = query.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        if (needle.isEmpty()) {
            return OPTIONS;
        }
        List<Option> result = new ArrayList<>();
        for (Option option : OPTIONS) {
            String haystack = option.id().replace('_', ' ') + " "
                    + option.categoryId() + " "
                    + SEARCH_ALIASES.getOrDefault(option.id(), "");
            if (haystack.contains(needle)) {
                result.add(option);
            }
        }
        return result;
    }
}
