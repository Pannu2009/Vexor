package com.arzh.vexor.client.render.host.settings;

import com.arzh.vexor.client.render.bake.BakePayload;
import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.host.ConfigStore;
import com.arzh.vexor.client.render.host.HostConfig;
import com.arzh.vexor.client.render.host.SettingsBinding;
import com.arzh.vexor.client.render.screen.DraftSettings;
import com.arzh.vexor.client.render.screen.OptionCatalog;
import com.arzh.vexor.client.render.vault.MeshPayload;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;

/**
 * Lane-1 merge harness: one schema, one preset enum, 18 gates, gameplay
 * throttles default-off and preset-proof, payload conversion, catalog
 * defaults = BALANCED, store round-trip incl. unknown keys and legacy
 * host-format migration. Plain main, exit 1 on any failure.
 */
public final class Lane1ConfigTest {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    public static void main(String[] args) throws Exception {
        gatesAndPresets();
        catalogDefaults();
        storeRoundTrip();
        legacyMigration();
        shimsShareOneSchema();
        payloads();
        derivedViews();
        System.out.println("Lane1ConfigTest: " + checks + " checks, "
                + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void gatesAndPresets() {
        check(FeatureArea.values().length == 18, "exactly 18 feature areas");
        UnifiedSettings s = new UnifiedSettings();
        for (FeatureArea area : FeatureArea.values()) {
            check(s.gate(area) == area.defaultEnabled(),
                    "default gate " + area.id());
            if (area.gameplayThrottle()) {
                check(!s.gate(area), "gameplay throttle off by default " + area.id());
            }
        }
        check(!s.throttleEntityTicks() && !s.throttleBlockEntityTicks()
                && !s.skipDistantEntityRender(), "named throttles default off");
        check(!s.toSkipSettings().enabled(), "skip settings disabled by default");
        check(s.toExtras().keepSpawnChunksLoaded, "spawn chunks kept by default");
        check(s.toExtras().entityDistanceCapBlocks == 0, "entity cap off by default");

        EnumSet<FeatureArea> before = s.enabledAreas();
        for (QualityPreset preset : QualityPreset.values()) {
            s.applyPreset(preset);
            check(s.enabledAreas().equals(before),
                    "preset never touches gates: " + preset);
        }
        // Opt-in survives presets in both directions.
        s.setGate(FeatureArea.ENTITY_TICK_SKIP, true);
        s.applyPreset(QualityPreset.FASTEST);
        check(s.throttleEntityTicks(), "opted-in throttle survives FASTEST");
        check(s.renderDistanceSections == 6 && s.sightVisitCap == 2048,
                "FASTEST bundle r=6 cap=2048");
        s.applyPreset(QualityPreset.BALANCED);
        check(s.renderDistanceSections == 12 && s.sightVisitCap == 16384,
                "BALANCED bundle r=12 cap=16384");
        s.applyPreset(QualityPreset.BEST_VIDEO);
        check(s.renderDistanceSections == 20 && s.sightVisitCap == 65536,
                "BEST_VIDEO bundle r=20 cap=65536");
        check(s.throttleEntityTicks(), "opted-in throttle survives BEST_VIDEO");
    }

    private static void catalogDefaults() {
        // Fresh-install draft (catalog defaults) must equal BALANCED.
        DraftSettings draft = new DraftSettings();
        UnifiedSettings balanced = new UnifiedSettings();
        ScreenAdapter adapter = new ScreenAdapter(balanced);
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            boolean same = switch (option.kind()) {
                case TOGGLE -> draft.getToggle(option.id())
                        == adapter.getToggle(option.id());
                case STEPPED -> draft.getStepped(option.id())
                        == adapter.getStepped(option.id());
                case CHOICE -> draft.getChoice(option.id())
                        == adapter.getChoice(option.id());
            };
            check(same, "catalog default = BALANCED: " + option.id());
        }
    }

    private static void storeRoundTrip() throws Exception {
        Path dir = Files.createTempDirectory("vexor-lane1");
        Path file = dir.resolve("vexor.properties");
        UnifiedSettings s = new UnifiedSettings();
        s.setGate(FeatureArea.ENTITY_TICK_SKIP, true);
        s.setGate(FeatureArea.TEXT_BATCH, false);
        s.particleCapPerFrame = 5000;
        s.skipNearRadiusBlocks = 48;
        s.unknownKeys.put("future.key", "kept");
        SettingsStore.save(file, s);

        UnifiedSettings loaded = SettingsStore.load(file);
        check(loaded.throttleEntityTicks(), "round-trip opted-in gate");
        check(!loaded.gate(FeatureArea.TEXT_BATCH), "round-trip disabled gate");
        check(loaded.gate(FeatureArea.SECTION_BAKE), "round-trip default gate");
        check(!loaded.throttleBlockEntityTicks(), "round-trip other throttle off");
        check(loaded.particleCapPerFrame == 5000, "round-trip extras cap");
        check(loaded.skipNearRadiusBlocks == 48, "round-trip skip radius");
        check("kept".equals(loaded.unknownKeys.get("future.key")),
                "round-trip unknown key preserved");
        String text = Files.readString(file);
        check(text.contains("gate.entity_tick_skip=true"), "gate key written");
        check(!text.contains("gate.section_bake"), "default gates not written");

        // Version-1 file (no gate keys) loads with throttles off.
        Path v1 = dir.resolve("v1.properties");
        Files.writeString(v1, "version=1\nrenderDistanceSections=9\n");
        UnifiedSettings old = SettingsStore.load(v1);
        check(old.renderDistanceSections == 9, "v1 file loads");
        check(!old.throttleEntityTicks(), "v1 file throttles stay off");

        // Malformed gate value keeps the default, never throws.
        Path bad = dir.resolve("bad.properties");
        Files.writeString(bad, "gate.entity_tick_skip=banana\n");
        check(!SettingsStore.load(bad).throttleEntityTicks(),
                "malformed gate keeps default off");
        check(SettingsStore.loadOrDefault(dir.resolve("missing.properties")) != null,
                "loadOrDefault missing file");
    }

    private static void legacyMigration() throws Exception {
        Path dir = Files.createTempDirectory("vexor-lane1-legacy");
        Path file = dir.resolve("vexor.txt");
        Files.writeString(file, "# vexor config\nschema=1\npreset=FASTEST\n"
                + "option.render_distance=9\noption.perf_overlay=true\n"
                + "throttle.entity_ticks=true\nfuture.key=kept\n");
        ConfigStore store = new ConfigStore();
        HostConfig loaded = store.readConfig(file);
        check(new SettingsBinding(loaded).getStepped("render_distance") == 9,
                "legacy stepped mapped");
        check(loaded.settings().perfOverlay, "legacy toggle mapped");
        check(loaded.throttleEntityTicks(), "legacy throttle mapped");
        check(!loaded.throttleBlockEntityTicks(), "legacy other throttle off");
        check("kept".equals(loaded.settings().unknownKeys.get("future.key")),
                "legacy unknown preserved");
        check(store.save(file, loaded), "legacy save writes new format");
        check(Files.readString(file).contains("gate.entity_tick_skip=true"),
                "saved file is new format");
    }

    private static void shimsShareOneSchema() {
        HostConfig config = new HostConfig();
        SettingsBinding binding = new SettingsBinding(config);
        binding.setStepped("render_distance", 9);
        check(config.settings().renderDistanceSections == 9,
                "binding writes the schema");
        check(config.renderer().renderDistanceSections == 9,
                "renderer view follows schema");
        config.settings().perfOverlay = true;
        check(binding.getToggle("perf_overlay"), "schema writes reach binding");
        for (QualityPreset preset : QualityPreset.values()) {
            check(binding.applyPreset(preset), "shim preset ok " + preset);
            check(!config.throttleEntityTicks(),
                    "shim preset keeps throttles off " + preset);
        }
        binding.applyPreset(QualityPreset.FASTEST);
        check(config.renderer().sightVisitCap == 2048, "shim FASTEST cap 2048");
    }

    private static void payloads() {
        byte[] bytes = new byte[128];
        BakePayload transport = new BakePayload(bytes, 1);
        MeshPayload stored = MeshPayload.adopt(
                transport.vertexBytes(), new byte[0], transport.quadCount());
        check(stored.quadCount() == 1 && stored.byteSize() == 128,
                "adopt converts transport to stored");
        check(stored.packedVertices() != bytes, "stored access copies out");
        byte[] source = new byte[16];
        MeshPayload copied = new MeshPayload(source, new byte[4], 2);
        source[0] = 7;
        check(copied.packedVertices()[0] == 0, "constructor still copies in");
    }

    private static void derivedViews() {
        VexorSettings core = new VexorSettings();
        core.applyPreset(QualityPreset.FASTEST);
        check(core.renderDistanceSections == 6 && core.sightVisitCap == 2048,
                "core view FASTEST matches schema bundle");
        UnifiedSettings s = new UnifiedSettings();
        s.applyPreset(QualityPreset.FASTEST);
        VexorSettings view = new VexorSettings();
        s.applyTo(view);
        check(view.renderDistanceSections == core.renderDistanceSections
                && view.sightVisitCap == core.sightVisitCap
                && view.smoothLighting == core.smoothLighting,
                "schema and core view agree on FASTEST");
        s.skipNearRadiusBlocks = -5;
        check(s.toSkipSettings().nearRadiusBlocks() > 0,
                "skip view sanitises bad radius instead of throwing");
    }
}
