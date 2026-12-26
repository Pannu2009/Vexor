package com.arzh.vexor.client.render.host.settings;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.screen.DraftSettings;
import com.arzh.vexor.client.render.screen.OptionCatalog;
import com.arzh.vexor.client.render.screen.PerfSampler;
import com.arzh.vexor.client.render.screen.PresetDeck;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Plain-Java test (main method, no framework) for the unified settings
 * schema, its store, the screen adapter and the overlay hook.
 */
public final class SettingsLaneTest {

    public static void main(String[] args) throws Exception {
        presetTable();
        presetLeavesPreferencesAlone();
        derivedCap();
        storeRoundTrip();
        storeMissingAndClamp();
        adapterMapping();
        adapterPresetLabel();
        coreBridge();
        overlayStats();
        System.out.println("SettingsLaneTest PASS");
    }

    // ---- presets ----

    private static void presetTable() {
        UnifiedSettings s = new UnifiedSettings();

        // Fresh install is BALANCED in every field, label included.
        assertPreset(s, QualityPreset.BALANCED);
        check("default label", s.preset == QualityPreset.BALANCED && !s.presetModified);

        s.applyPreset(QualityPreset.FASTEST);
        assertPreset(s, QualityPreset.FASTEST);
        // The reconciled divergence: 6, not the core model's old 8.
        checkEquals("fastest render distance", 6, s.renderDistanceSections);
        checkEquals("fastest sight cap", 2048, s.sightVisitCap);
        check("fastest clouds off", s.clouds == UnifiedSettings.Clouds.OFF);
        check("fastest particles minimal",
                s.particles == UnifiedSettings.Particles.MINIMAL);
        check("fastest resort off", !s.resortTranslucent);

        s.applyPreset(QualityPreset.BEST_VIDEO);
        assertPreset(s, QualityPreset.BEST_VIDEO);
        checkEquals("best render distance", 20, s.renderDistanceSections);
        checkEquals("best sight cap", 65536, s.sightVisitCap);
        checkEquals("best frame cap", 60, s.frameCap);
        check("best vsync on", s.vsync);

        s.applyPreset(QualityPreset.BALANCED);
        assertPreset(s, QualityPreset.BALANCED);
        checkEquals("balanced sight cap", 16384, s.sightVisitCap);
    }

    /** Every preset-controlled field, per preset. Mirrors the lane report table. */
    private static void assertPreset(UnifiedSettings s, QualityPreset p) {
        switch (p) {
            case FASTEST -> {
                checkEquals("F render", 6, s.renderDistanceSections);
                checkEquals("F cap", 2048, s.sightVisitCap);
                checkEquals("F sim", 5, s.simulationDistance);
                checkEquals("F biome", 0, s.biomeBlend);
                check("F clouds", s.clouds == UnifiedSettings.Clouds.OFF);
                check("F fancy", !s.fancyLeaves);
                check("F smooth", !s.smoothLighting);
                check("F shadows", !s.entityShadows);
                checkEquals("F mipmap", 0, s.mipmapLevels);
                check("F particles", s.particles == UnifiedSettings.Particles.MINIMAL);
                check("F weather", !s.weatherEffects);
                check("F vignette", !s.vignette);
                checkEquals("F frameCap", 0, s.frameCap);
                check("F vsync", !s.vsync);
                check("F occlusion", s.occlusionCulling);
                check("F resort", !s.resortTranslucent);
            }
            case BALANCED -> {
                checkEquals("B render", 12, s.renderDistanceSections);
                checkEquals("B cap", 16384, s.sightVisitCap);
                checkEquals("B sim", 10, s.simulationDistance);
                checkEquals("B biome", 2, s.biomeBlend);
                check("B clouds", s.clouds == UnifiedSettings.Clouds.FLAT);
                check("B fancy", s.fancyLeaves);
                check("B smooth", s.smoothLighting);
                check("B shadows", s.entityShadows);
                checkEquals("B mipmap", 4, s.mipmapLevels);
                check("B particles", s.particles == UnifiedSettings.Particles.REDUCED);
                check("B weather", s.weatherEffects);
                check("B vignette", s.vignette);
                checkEquals("B frameCap", 0, s.frameCap);
                check("B vsync", !s.vsync);
                check("B occlusion", s.occlusionCulling);
                check("B resort", s.resortTranslucent);
            }
            case BEST_VIDEO -> {
                checkEquals("V render", 20, s.renderDistanceSections);
                checkEquals("V cap", 65536, s.sightVisitCap);
                checkEquals("V sim", 12, s.simulationDistance);
                checkEquals("V biome", 5, s.biomeBlend);
                check("V clouds", s.clouds == UnifiedSettings.Clouds.VOLUMETRIC);
                check("V fancy", s.fancyLeaves);
                check("V smooth", s.smoothLighting);
                check("V shadows", s.entityShadows);
                checkEquals("V mipmap", 4, s.mipmapLevels);
                check("V particles", s.particles == UnifiedSettings.Particles.ALL);
                check("V weather", s.weatherEffects);
                check("V vignette", s.vignette);
                checkEquals("V frameCap", 60, s.frameCap);
                check("V vsync", s.vsync);
                check("V occlusion", s.occlusionCulling);
                check("V resort", s.resortTranslucent);
            }
        }
        check("label " + p, s.preset == p && !s.presetModified);
        check("matches " + p, s.matchesScreenPreset(p));
    }

    private static void presetLeavesPreferencesAlone() {
        UnifiedSettings s = new UnifiedSettings();
        s.enabled = false;
        s.perfOverlay = true;
        s.bakeThreads = 3;
        s.guiScale = 2;
        for (QualityPreset p : QualityPreset.values()) {
            s.applyPreset(p);
            check("enabled untouched " + p, !s.enabled);
            check("overlay untouched " + p, s.perfOverlay);
            checkEquals("bake untouched " + p, 3, s.bakeThreads);
            checkEquals("gui untouched " + p, 2, s.guiScale);
        }
    }

    private static void derivedCap() {
        checkEquals("cap r6", 2048, UnifiedSettings.derivedSightVisitCap(6));
        checkEquals("cap r12", 16384, UnifiedSettings.derivedSightVisitCap(12));
        checkEquals("cap r20", 65536, UnifiedSettings.derivedSightVisitCap(20));
        checkEquals("cap clamps low", 256, UnifiedSettings.derivedSightVisitCap(2));
        // Never below the sight module's own 1.25x sphere sizing.
        for (int r = 2; r <= 32; r++) {
            double sphere = 4.0 / 3.0 * Math.PI * r * r * r;
            check("cap covers sight sizing r=" + r,
                    UnifiedSettings.derivedSightVisitCap(r) >= Math.ceil(sphere * 1.25));
        }
        // Radius change re-derives; unchanged radius keeps a custom cap.
        UnifiedSettings s = new UnifiedSettings();
        s.sightVisitCap = 9999;
        s.setRenderDistanceSections(12);
        checkEquals("custom cap kept", 9999, s.sightVisitCap);
        s.setRenderDistanceSections(6);
        checkEquals("cap re-derived", 2048, s.sightVisitCap);
        s.setRenderDistanceSections(999);
        checkEquals("radius clamped", 32, s.renderDistanceSections);
    }

    // ---- store ----

    private static void storeRoundTrip() throws Exception {
        Path dir = Files.createTempDirectory("vexor-settings-test");
        Path file = dir.resolve("nested/deeper/settings.properties");

        UnifiedSettings s = new UnifiedSettings();
        s.applyPreset(QualityPreset.FASTEST);
        s.enabled = false;
        s.perfOverlay = true;
        s.bakeThreads = 5;
        s.guiScale = 3;
        s.frameCap = 120;
        s.presetModified = true;
        SettingsStore.save(file, s);
        check("parent dirs created", Files.isRegularFile(file));
        try (Stream<Path> leftovers = Files.list(file.getParent())) {
            check("no temp file left",
                    leftovers.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }

        UnifiedSettings loaded = SettingsStore.load(file);
        check("rt enabled", !loaded.enabled);
        checkEquals("rt render", 6, loaded.renderDistanceSections);
        checkEquals("rt cap", 2048, loaded.sightVisitCap);
        checkEquals("rt bake", 5, loaded.bakeThreads);
        check("rt smooth", !loaded.smoothLighting);
        check("rt resort", !loaded.resortTranslucent);
        check("rt overlay", loaded.perfOverlay);
        checkEquals("rt sim", 5, loaded.simulationDistance);
        checkEquals("rt biome", 0, loaded.biomeBlend);
        check("rt clouds", loaded.clouds == UnifiedSettings.Clouds.OFF);
        check("rt fancy", !loaded.fancyLeaves);
        check("rt shadows", !loaded.entityShadows);
        checkEquals("rt mipmap", 0, loaded.mipmapLevels);
        check("rt particles", loaded.particles == UnifiedSettings.Particles.MINIMAL);
        check("rt weather", !loaded.weatherEffects);
        check("rt vignette", !loaded.vignette);
        checkEquals("rt frameCap", 120, loaded.frameCap);
        check("rt vsync", !loaded.vsync);
        check("rt occlusion", loaded.occlusionCulling);
        checkEquals("rt gui", 3, loaded.guiScale);
        check("rt preset", loaded.preset == QualityPreset.FASTEST);
        check("rt modified", loaded.presetModified);

        // Overwriting an existing file works and replaces content.
        loaded.applyPreset(QualityPreset.BEST_VIDEO);
        SettingsStore.save(file, loaded);
        checkEquals("overwrite render", 20,
                SettingsStore.load(file).renderDistanceSections);
    }

    private static void storeMissingAndClamp() throws Exception {
        Path dir = Files.createTempDirectory("vexor-settings-test");
        UnifiedSettings missing = SettingsStore.load(dir.resolve("nope.properties"));
        checkEquals("missing file defaults", 12, missing.renderDistanceSections);
        check("missing file preset", missing.preset == QualityPreset.BALANCED);

        Path file = dir.resolve("messy.properties");
        Files.writeString(file, String.join("\n",
                "renderDistanceSections=999",
                "simulationDistance=-5",
                "biomeBlend=99",
                "mipmapLevels=42",
                "frameCap=137",
                "bakeThreads=999",
                "guiScale=9",
                "sightVisitCap=not-a-number",
                "clouds=bogus",
                "particles=all",
                "preset=fastest",
                "vsync=maybe",
                "unknownFutureKey=whatever",
                "version=99"));
        UnifiedSettings s = SettingsStore.load(file);
        checkEquals("clamp render", 32, s.renderDistanceSections);
        checkEquals("clamp sim", 2, s.simulationDistance);
        checkEquals("clamp biome", 7, s.biomeBlend);
        checkEquals("clamp mipmap", 4, s.mipmapLevels);
        checkEquals("frameCap snapped", 140, s.frameCap);
        checkEquals("clamp bake", 64, s.bakeThreads);
        checkEquals("clamp gui", 4, s.guiScale);
        // Malformed cap derives from the clamped radius.
        checkEquals("cap derived on load",
                UnifiedSettings.derivedSightVisitCap(32), s.sightVisitCap);
        check("bogus clouds fallback", s.clouds == UnifiedSettings.Clouds.FLAT);
        check("lowercase particles parsed",
                s.particles == UnifiedSettings.Particles.ALL);
        check("lowercase preset parsed", s.preset == QualityPreset.FASTEST);
        check("bogus bool fallback", !s.vsync);

        // Explicit cap in file wins over derivation, then clamps.
        Files.writeString(file, "renderDistanceSections=6\nsightVisitCap=999999999\n");
        // 999999999 fits an int; sanitise clamps to the schema ceiling.
        checkEquals("explicit cap clamped", 262144,
                SettingsStore.load(file).sightVisitCap);
        Files.writeString(file, "renderDistanceSections=6\nsightVisitCap=5000\n");
        checkEquals("explicit cap kept", 5000, SettingsStore.load(file).sightVisitCap);
    }

    // ---- adapter ----

    private static void adapterMapping() {
        UnifiedSettings s = new UnifiedSettings();
        ScreenAdapter a = new ScreenAdapter(s);

        // Every catalog id round-trips through the adapter: none unmapped.
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            switch (option.kind()) {
                case TOGGLE -> {
                    a.setToggle(option.id(), !a.getToggle(option.id()));
                    boolean flipped = a.getToggle(option.id());
                    a.setToggle(option.id(), !flipped);
                    check("toggle mapped " + option.id(), a.getToggle(option.id()) != flipped);
                }
                case STEPPED -> {
                    int probe = option.min() == option.max() ? option.min()
                            : option.min() + option.step();
                    a.setStepped(option.id(), probe);
                    checkEquals("stepped mapped " + option.id(), probe,
                            a.getStepped(option.id()));
                }
                case CHOICE -> {
                    int last = option.choices().size() - 1;
                    a.setChoice(option.id(), last);
                    checkEquals("choice mapped " + option.id(), last,
                            a.getChoice(option.id()));
                }
            }
        }

        // Spot-check the id-to-field wiring, not just round-trip symmetry.
        a.setStepped("render_distance", 6);
        checkEquals("render field", 6, s.renderDistanceSections);
        checkEquals("render re-derives cap", 2048, s.sightVisitCap);
        a.setStepped("bake_workers", 4);
        checkEquals("bake field", 4, s.bakeThreads);
        a.setChoice("clouds", 0);
        check("clouds field", s.clouds == UnifiedSettings.Clouds.OFF);
        a.setChoice("particles", 2);
        check("particles field", s.particles == UnifiedSettings.Particles.ALL);
        a.setToggle("perf_overlay", true);
        check("overlay field", s.perfOverlay);

        // Clamp/snap mirrors the catalog grid.
        a.setStepped("render_distance", 999);
        checkEquals("adapter clamp render", 32, s.renderDistanceSections);
        a.setStepped("frame_cap", 137);
        checkEquals("adapter snap frame cap", 140, s.frameCap);
        a.setStepped("bake_workers", 99);
        checkEquals("adapter bake slider cap", 16, s.bakeThreads);
        a.setChoice("clouds", 99);
        check("adapter clamp choice", s.clouds == UnifiedSettings.Clouds.VOLUMETRIC);
        a.setChoice("clouds", -3);
        check("adapter clamp choice low", s.clouds == UnifiedSettings.Clouds.OFF);

        // Renderer-only bonus ids.
        a.setToggle("renderer_enabled", false);
        check("bonus enabled", !s.enabled);
        a.setToggle("resort_translucent", false);
        check("bonus resort", !s.resortTranslucent);
        a.setStepped("sight_visit_cap", 5000);
        checkEquals("bonus cap", 5000, s.sightVisitCap);

        // Unknown ids: read fallback, write ignored.
        check("unknown toggle", !a.getToggle("no_such_option"));
        checkEquals("unknown stepped", 0, a.getStepped("no_such_option"));
        checkEquals("unknown choice", 0, a.getChoice("no_such_option"));
        a.setToggle("no_such_option", true);
        a.setStepped("no_such_option", 7);
        a.setChoice("no_such_option", 1);
        check("unknown write ignored", !a.getToggle("no_such_option"));
    }

    private static void adapterPresetLabel() {
        UnifiedSettings s = new UnifiedSettings();
        ScreenAdapter a = new ScreenAdapter(s);

        // Screen path: preset deck into a draft, commit through the adapter.
        DraftSettings draft = new DraftSettings(a);
        PresetDeck.apply(
                QualityPreset.FASTEST, draft);
        draft.commitTo(a);
        checkEquals("deck fastest render", 6, s.renderDistanceSections);
        checkEquals("deck fastest cap derived", 2048, s.sightVisitCap);
        check("label fastest after commit",
                s.preset == QualityPreset.FASTEST && !s.presetModified);

        // One tweak flips modified; undoing it restores the clean label.
        a.setToggle("vignette", true);
        check("tweak marks modified", s.presetModified
                && s.preset == QualityPreset.FASTEST);
        a.setToggle("vignette", false);
        check("undo clears modified", !s.presetModified);

        // Interface preferences do not dirty the label.
        a.setToggle("perf_overlay", true);
        a.setStepped("gui_scale", 2);
        check("interface prefs keep label", !s.presetModified);

        // Direct screen-preset path applies the full bundle, resort included.
        a.applyScreenPreset(
                QualityPreset.BEST_VIDEO);
        assertPreset(s, QualityPreset.BEST_VIDEO);
        a.applyScreenPreset(
                QualityPreset.FASTEST);
        check("full bundle resort off", !s.resortTranslucent);
    }

    private static void coreBridge() {
        VexorSettings core = new VexorSettings();
        core.applyPreset(QualityPreset.FASTEST); // one bundle everywhere: render 6
        UnifiedSettings s = UnifiedSettings.fromCore(core);
        checkEquals("fromCore render kept", 6, s.renderDistanceSections);
        check("fromCore label honest", s.presetModified);

        s.applyPreset(QualityPreset.FASTEST);
        s.applyTo(core);
        checkEquals("applyTo render reconciled", 6, core.renderDistanceSections);
        checkEquals("applyTo cap", 2048, core.sightVisitCap);
        check("applyTo preset", core.preset == QualityPreset.FASTEST);
    }

    // ---- overlay ----

    private static void overlayStats() {
        PerfSampler sampler = new PerfSampler(240, () -> 0L, () -> 0.25,
                () -> new long[]{512L * 1048576L, 2048L * 1048576L});
        OverlayHook hook = new OverlayHook(sampler, null);

        checkClose("empty current", 0.0, hook.snapshot().currentFps());
        // 60 FPS stream: 16.666...ms frames.
        for (int i = 0; i < 120; i++) {
            hook.onFrame(16_666_667L);
        }
        OverlayHook.Snapshot snap = hook.snapshot();
        checkClose("60fps current", 60.0, snap.currentFps(), 0.01);
        checkClose("60fps average", 60.0, snap.averageFps(), 0.01);
        checkClose("60fps min", 60.0, snap.minFps(), 0.01);
        checkClose("cpu percent", 25.0, snap.cpuPercent(), 1e-9);
        checkClose("ram used mb", 512.0, snap.ramUsedMb(), 1e-9);
        checkClose("ram max mb", 2048.0, snap.ramMaxMb(), 1e-9);

        // One 100ms spike: min collapses to 10, average barely moves.
        hook.onFrame(100_000_000L);
        snap = hook.snapshot();
        checkClose("spike current", 10.0, snap.currentFps(), 0.01);
        checkClose("spike min", 10.0, snap.minFps(), 0.01);
        check("spike average holds", snap.averageFps() > 55.0
                && snap.averageFps() < 60.0);

        // Unknown CPU stays -1.
        OverlayHook unknown = new OverlayHook(
                new PerfSampler(8, () -> 0L, () -> -1.0, () -> new long[]{0L, 1L}),
                null);
        unknown.onFrame(16_666_667L);
        checkClose("unknown cpu", -1.0, unknown.snapshot().cpuPercent(), 1e-9);

        // Gating: bound to settings with overlay off, frames are not recorded.
        UnifiedSettings s = new UnifiedSettings();
        OverlayHook gated = new OverlayHook(
                new PerfSampler(240, () -> 0L, () -> -1.0,
                        () -> new long[]{0L, 1048576L}), s);
        check("gated off", !gated.isEnabled());
        gated.onFrame(16_666_667L);
        checkClose("gated records nothing", 0.0, gated.snapshot().currentFps());
        s.perfOverlay = true;
        check("gated on", gated.isEnabled());
        gated.onFrame(16_666_667L);
        checkClose("gated records when on", 60.0,
                gated.snapshot().currentFps(), 0.01);

        // Live default hook: real CPU/RAM sources answer sanely.
        OverlayHook live = new OverlayHook();
        live.onFrame(16_666_667L);
        OverlayHook.Snapshot liveSnap = live.snapshot();
        check("live cpu sane", liveSnap.cpuPercent() == -1.0
                || (liveSnap.cpuPercent() >= 0.0 && liveSnap.cpuPercent() <= 100.0));
        check("live ram sane", liveSnap.ramMaxMb() > 0
                && liveSnap.ramUsedMb() >= 0
                && liveSnap.ramUsedMb() <= liveSnap.ramMaxMb());
    }

    // ---- assertions ----

    private static void check(String what, boolean condition) {
        if (!condition) {
            throw new AssertionError(what);
        }
    }

    private static void checkEquals(String what, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }

    private static void checkClose(String what, double expected, double actual) {
        checkClose(what, expected, actual, 1e-9);
    }

    private static void checkClose(String what, double expected, double actual, double eps) {
        if (Math.abs(expected - actual) > eps) {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }
}
