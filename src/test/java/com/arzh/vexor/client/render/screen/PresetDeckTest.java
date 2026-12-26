package com.arzh.vexor.client.render.screen;

import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;

/** Plain-Java test (main method, no framework) for presets + draft binding. */
public final class PresetDeckTest {

    public static void main(String[] args) {
        DraftSettings settings = new DraftSettings();

        // Defaults sanity.
        assertEquals("default render distance", 12, settings.getStepped("render_distance"));
        assertTrue("default perf overlay off", !settings.getToggle("perf_overlay"));

        // FASTEST lowers distance and turns fill-heavy features off.
        PresetDeck.apply(QualityPreset.FASTEST, settings);
        assertEquals("fastest render distance", 6, settings.getStepped("render_distance"));
        assertEquals("fastest clouds", 0, settings.getChoice("clouds"));
        assertEquals("fastest particles", 0, settings.getChoice("particles"));
        assertTrue("fastest shadows off", !settings.getToggle("entity_shadows"));

        // BEST_VIDEO raises distance, caps frames, enables vsync.
        PresetDeck.apply(QualityPreset.BEST_VIDEO, settings);
        assertEquals("best render distance", 20, settings.getStepped("render_distance"));
        assertEquals("best frame cap", 60, settings.getStepped("frame_cap"));
        assertTrue("best vsync on", settings.getToggle("vsync"));
        assertEquals("best clouds", 2, settings.getChoice("clouds"));

        // Presets must not touch interface preferences.
        settings.setToggle("perf_overlay", true);
        PresetDeck.apply(QualityPreset.BALANCED, settings);
        assertTrue("overlay untouched by preset", settings.getToggle("perf_overlay"));
        assertEquals("balanced render distance", 12, settings.getStepped("render_distance"));

        // Draft commit copies into a live object; uncommitted edits do not.
        DraftSettings live = new DraftSettings();
        DraftSettings draft = new DraftSettings(live);
        draft.setStepped("render_distance", 30);
        assertEquals("live unchanged before commit", 12, live.getStepped("render_distance"));
        draft.commitTo(live);
        assertEquals("live updated after commit", 30, live.getStepped("render_distance"));

        // Stepped values clamp and snap to the step grid (frame cap step 10).
        draft.setStepped("frame_cap", 137);
        assertEquals("frame cap snapped", 140, draft.getStepped("frame_cap"));
        draft.setStepped("render_distance", 999);
        assertEquals("render distance clamped", 32, draft.getStepped("render_distance"));

        // Search finds options across categories.
        assertTrue("search render", OptionCatalog.search("render dist").stream()
                .anyMatch(o -> o.id().equals("render_distance")));
        assertTrue("search empty query returns all",
                OptionCatalog.search("").size() == OptionCatalog.all().size());

        System.out.println("PresetDeckTest PASS");
    }

    private static void assertEquals(String what, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }

    private static void assertTrue(String what, boolean condition) {
        if (!condition) {
            throw new AssertionError(what);
        }
    }
}
