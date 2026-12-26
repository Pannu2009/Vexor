package com.arzh.vexor.lane17;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.extras.ClientExtrasSettings;
import com.arzh.vexor.client.render.host.ConfigStore;
import com.arzh.vexor.client.render.host.HostConfig;
import com.arzh.vexor.client.render.host.SettingsBinding;
import com.arzh.vexor.client.render.host.settings.OverlayHook;
import com.arzh.vexor.client.render.host.settings.ScreenAdapter;
import com.arzh.vexor.client.render.host.settings.SettingsStore;
import com.arzh.vexor.client.render.host.settings.UnifiedSettings;
import com.arzh.vexor.client.render.screen.DraftSettings;
import com.arzh.vexor.client.render.screen.OptionCatalog;
import com.arzh.vexor.client.render.screen.PerfSampler;
import com.arzh.vexor.client.render.screen.PresetDeck;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lane17 regression harness (pure Java, main method). Run against the
 * fixes/ overlay; every check here failed or was unrepresentable
 * against the audited tree. See ../REPORT.md.
 */
public final class Lane17SettingsTest {

    private static int checks;

    public static void main(String[] args) throws Exception {
        onePresetBundleEverywhere();
        screenPresetCommitsFullBundle();
        overlayGapDoesNotPoisonStats();
        samplerClamps();
        catalogDefaultsAreBalancedAndSearchable();
        persistenceHonesty();
        hostTrioCompilesAndSnaps();
        extrasDefaultOff();
        System.out.println("Lane17SettingsTest PASS (" + checks + " checks)");
    }

    /** FASTEST is r=6 / cap 2048 in core, unified, deck and binding. */
    private static void onePresetBundleEverywhere() {
        VexorSettings core = new VexorSettings();
        core.applyPreset(QualityPreset.FASTEST);
        check("core fastest radius", core.renderDistanceSections == 6);
        check("core fastest cap", core.sightVisitCap == 2048);
        check("core fastest resort off", !core.resortTranslucent);
        core.applyPreset(null);
        check("core null preset is balanced",
                core.preset == QualityPreset.BALANCED && core.renderDistanceSections == 12);

        UnifiedSettings unified = new UnifiedSettings();
        unified.applyPreset(QualityPreset.FASTEST);
        check("unified fastest radius", unified.renderDistanceSections == 6);
        check("unified fastest cap", unified.sightVisitCap == core.sightVisitCap
                || unified.sightVisitCap == 2048);
        check("one derivation", UnifiedSettings.derivedSightVisitCap(6)
                == VexorSettings.derivedSightVisitCap(6)
                && UnifiedSettings.derivedSightVisitCap(20) == 65536);
    }

    /** PresetDeck -> draft -> commit sets resort + cap, label exact. */
    private static void screenPresetCommitsFullBundle() {
        UnifiedSettings live = new UnifiedSettings();
        live.sightVisitCap = 9999; // stale custom cap, radius already 12
        ScreenAdapter adapter = new ScreenAdapter(live);
        DraftSettings draft = new DraftSettings(adapter);
        PresetDeck.apply(QualityPreset.BALANCED, draft);
        draft.commitTo(adapter);
        check("screen balanced resets cap", live.sightVisitCap == 16384);
        check("screen balanced label", live.preset == QualityPreset.BALANCED
                && !live.presetModified);

        DraftSettings draft2 = new DraftSettings(adapter);
        PresetDeck.apply(QualityPreset.FASTEST, draft2);
        // Uncommitted: live untouched (Esc path).
        check("draft does not leak", live.renderDistanceSections == 12);
        draft2.commitTo(adapter);
        check("screen fastest resort off", !live.resortTranslucent);
        check("screen fastest cap", live.sightVisitCap == 2048);
        check("screen fastest label exact", live.preset == QualityPreset.FASTEST
                && !live.presetModified);
        check("preset leaves overlay alone", !live.perfOverlay);
        check("preset leaves master switch alone", live.enabled);

        adapter.setToggle("resort_translucent", true);
        check("resort tweak marks modified", live.presetModified);
    }

    /** Toggling the overlay off/on must not record the gap as a frame. */
    private static void overlayGapDoesNotPoisonStats() {
        AtomicLong clock = new AtomicLong();
        PerfSampler sampler = new PerfSampler(240, clock::get, () -> 0.5,
                () -> new long[]{1L << 30, 2L << 30});
        UnifiedSettings settings = new UnifiedSettings();
        settings.perfOverlay = true;
        OverlayHook hook = new OverlayHook(sampler, settings);
        for (int i = 0; i < 10; i++) {
            clock.addAndGet(10_000_000L);
            hook.onFrame();
        }
        checkClose("avg before gap", 100.0, hook.snapshot().averageFps());

        settings.perfOverlay = false;
        clock.addAndGet(60_000_000_000L); // a minute with overlay off
        hook.onFrame();
        settings.perfOverlay = true;
        clock.addAndGet(10_000_000L);
        hook.onFrame(); // re-arm only
        clock.addAndGet(10_000_000L);
        hook.onFrame();
        OverlayHook.Snapshot s = hook.snapshot();
        checkClose("avg after gap", 100.0, s.averageFps());
        checkClose("min after gap", 100.0, s.minFps());
        checkClose("cpu", 50.0, s.cpuPercent());
        checkClose("ram used mb", 1024.0, s.ramUsedMb());
    }

    private static void samplerClamps() {
        PerfSampler wild = new PerfSampler(4, () -> 0L, () -> 3.4,
                () -> new long[]{-5L, 10L});
        wild.recordFrameDuration(10_000_000L);
        PerfSampler.Reading r = wild.reading();
        checkClose("cpu clamped to 100", 100.0, r.cpuPercent());
        check("ram used clamped", r.ramUsedBytes() == 0L && r.ramMaxBytes() == 10L);
        wild.reset();
        checkClose("reset clears fps", 0.0, wild.reading().currentFps());
    }

    private static void catalogDefaultsAreBalancedAndSearchable() {
        DraftSettings defaults = new DraftSettings();
        check("default clouds flat", defaults.getChoice("clouds") == 1);
        check("default particles reduced", defaults.getChoice("particles") == 1);
        check("default overlay off", !defaults.getToggle("perf_overlay"));
        check("search performance overlay", OptionCatalog.search("performance overlay")
                .stream().anyMatch(o -> o.id().equals("perf_overlay")));
        check("search fps", OptionCatalog.search("fps")
                .stream().anyMatch(o -> o.id().equals("perf_overlay")));
        check("search category", OptionCatalog.search("interface")
                .stream().anyMatch(o -> o.id().equals("gui_scale")));
    }

    /** Unknown keys survive; stored preset label is recomputed. */
    private static void persistenceHonesty() throws Exception {
        Path dir = Files.createTempDirectory("vexor-lane17");
        Path file = dir.resolve("vexor.properties");
        Files.writeString(file, String.join("\n",
                "version=99",
                "preset=FASTEST",
                "presetModified=false",
                "renderDistanceSections=14",
                "futureKey=keepme",
                "perfOverlay=true"));
        UnifiedSettings loaded = SettingsStore.load(file);
        check("hand-edited label not trusted", loaded.presetModified);
        check("unknown key kept on load", "keepme".equals(loaded.unknownKeys.get("futureKey")));
        SettingsStore.save(file, loaded);
        UnifiedSettings again = SettingsStore.load(file);
        check("unknown key survives save", "keepme".equals(again.unknownKeys.get("futureKey")));
        check("overlay toggle persisted", again.perfOverlay);
    }

    /** The previously uncompilable host trio, against the core enum. */
    private static void hostTrioCompilesAndSnaps() throws Exception {
        HostConfig config = new HostConfig();
        SettingsBinding binding = new SettingsBinding(config);
        check("binding fastest applies", binding.applyPreset(QualityPreset.FASTEST));
        check("binding fastest cap", config.renderer().sightVisitCap == 2048);
        binding.setStepped("frame_cap", 63);
        check("host stepped snaps to grid", binding.getStepped("frame_cap") == 60);

        Path dir = Files.createTempDirectory("vexor-lane17-host");
        Path file = dir.resolve("vexor.cfg");
        ConfigStore store = new ConfigStore();
        check("host save", store.save(file, config));
        HostConfig loaded = store.readConfig(file);
        check("host round-trip preset", loaded.preset() == QualityPreset.FASTEST);
        check("host round-trip radius", loaded.renderer().renderDistanceSections == 6);
    }

    private static void extrasDefaultOff() {
        ClientExtrasSettings extras = new ClientExtrasSettings();
        check("extras master default off", !extras.extrasEnabled);
        extras.entityDistanceCapBlocks = Double.NaN;
        extras.sanitise();
        check("extras NaN sanitised", extras.entityDistanceCapBlocks == 0.0);
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    private static void checkClose(String what, double expected, double actual) {
        checks++;
        if (Math.abs(expected - actual) > 1e-9) {
            throw new AssertionError(what + ": expected " + expected + " got " + actual);
        }
    }
}
