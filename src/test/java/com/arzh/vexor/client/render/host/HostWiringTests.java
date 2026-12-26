package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.bake.BakeCrew;
import com.arzh.vexor.client.render.bake.BakePayload;
import com.arzh.vexor.client.render.bake.SectionRef;
import com.arzh.vexor.client.render.bake.SectionSnapshot;
import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.ArenaAllocator;
import com.arzh.vexor.client.render.draw.DrawBatch;
import com.arzh.vexor.client.render.draw.FrameState;
import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.draw.GlFailureGate;
import com.arzh.vexor.client.render.draw.TerrainDrawLoop;
import com.arzh.vexor.client.render.draw.TerrainGlPort;
import com.arzh.vexor.client.render.screen.PerfSampler;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.sight.FrustumPlanes;
import com.arzh.vexor.client.render.sight.PortalMask;
import com.arzh.vexor.client.render.vault.SectionVault;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Plain-Java harness: pipeline end-to-end with fakes, config, presets. */
public final class HostWiringTests {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    private static final class FakePort implements TerrainGlPort {
        final List<DrawBatch.DrawEntry> drawn = new ArrayList<>();
        boolean fail;

        public void beginFrame(FrameState frame) {
            if (fail) {
                throw new IllegalStateException("fake gl failure");
            }
        }

        public void beginPass(SurfaceKind kind, FrameState frame) {
        }

        public void drawSection(DrawBatch.DrawEntry entry, float[] origin) {
            drawn.add(entry);
        }

        public void endFrame() {
        }
    }

    private static final class FakeBridge implements GlBridge {
        int writes;
        long bytesWritten;

        public int makeBuffer(int capacityBytes) {
            return 1;
        }

        public void dropBuffer(int buffer) {
        }

        public void writeBuffer(int buffer, int destinationOffset, ByteBuffer source) {
            writes++;
            bytesWritten += source.remaining();
        }

        public int issueFence() {
            return 1;
        }

        public boolean fenceDone(int fenceToken) {
            return true;
        }

        public void dropFence(int fenceToken) {
        }

        public void drawQuads(int vertexBuffer, int firstVertex, int quadCount) {
        }
    }

    private static FrustumPlanes hugeFrustum() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = 0.001f;
        m[15] = 1f;
        return FrustumPlanes.fromViewProjection(m);
    }

    private static FrameState frame() {
        float[] identity = new float[16];
        identity[0] = identity[5] = identity[10] = identity[15] = 1f;
        return new FrameState(8, 8, 8, identity, 7, 0.5f,
                new float[]{1, 1, 1}, new float[]{0, 0, 0}, 100f, 200f);
    }

    private static SectionSnapshot snapshot(SectionRef ref) {
        return new SectionSnapshot() {
            public SectionRef section() {
                return ref;
            }

            public int blockStateId(int x, int y, int z) {
                return 0;
            }

            public boolean cancellationRequested() {
                return false;
            }
        };
    }

    public static void main(String[] args) throws Exception {
        configRoundTrip();
        adapterAndPresets();
        overlayGate();
        pipelineEndToEnd();
        System.out.println("HostWiringTests: " + checks + " checks, "
                + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void configRoundTrip() throws Exception {
        Path dir = Files.createTempDirectory("vexor-host-test");
        Path file = dir.resolve("vexor.txt");
        ConfigStore store = new ConfigStore();
        HostConfig config = new HostConfig();
        SettingsBinding binding = new SettingsBinding(config);
        binding.setStepped("render_distance", 9);
        binding.setToggle("perf_overlay", true);
        binding.setChoice("clouds", 1);
        config.setThrottleEntityTicks(true);
        config.unknownKeys().put("future.key", "kept");
        check(store.save(file, config), "config save succeeds");

        HostConfig loaded = store.readConfig(file);
        SettingsBinding loadedBinding = new SettingsBinding(loaded);
        check(loadedBinding.getStepped("render_distance") == 9, "round-trip stepped");
        check(loadedBinding.getToggle("perf_overlay"), "round-trip toggle");
        check(loaded.renderer().perfOverlay, "round-trip mirrors into renderer settings");
        check(loadedBinding.getChoice("clouds") == 1, "round-trip choice");
        check(loaded.throttleEntityTicks(), "round-trip throttle opt-in preserved");
        check(!loaded.throttleBlockEntityTicks(), "other throttles stay off");
        check("kept".equals(loaded.unknownKeys().get("future.key")),
                "unknown keys preserved");

        Files.writeString(file, "option.render_distance=banana\nnonsense line\n");
        HostConfig corrupt = store.readConfig(file);
        check(corrupt.renderer().renderDistanceSections == 12,
                "corrupt config fails open to defaults");
        check(store.loadFailures() >= 2, "corrupt lines counted");
        check(store.readConfig(dir.resolve("missing.txt")) != null,
                "missing config yields defaults");
    }

    private static void adapterAndPresets() {
        HostConfig config = new HostConfig();
        SettingsBinding binding = new SettingsBinding(config);
        binding.setStepped("render_distance", 999);
        check(binding.getStepped("render_distance") == 32, "adapter clamps stepped");
        check(config.renderer().renderDistanceSections == 32,
                "adapter syncs renderer render distance");
        binding.setToggle("smooth_lighting", false);
        check(!config.renderer().smoothLighting, "adapter syncs smooth lighting");
        binding.setChoice("particles", 99);
        check(binding.getChoice("particles") == 2, "adapter clamps choice");

        check(!config.throttleEntityTicks() && !config.throttleBlockEntityTicks()
                && !config.skipDistantEntityRender(), "throttles default off");
        for (QualityPreset preset : QualityPreset.values()) {
            check(binding.applyPreset(preset), "preset applies: " + preset);
            check(!config.throttleEntityTicks() && !config.throttleBlockEntityTicks()
                    && !config.skipDistantEntityRender(),
                    "preset never enables throttles: " + preset);
        }
        binding.applyPreset(QualityPreset.FASTEST);
        check(binding.getStepped("render_distance") == 6, "fastest render distance");
        check(config.renderer().sightVisitCap == 2048, "fastest sight cap");
        config.setThrottleEntityTicks(true);
        binding.applyPreset(QualityPreset.BEST_VIDEO);
        check(config.throttleEntityTicks(),
                "preset does not clear an explicitly opted-in throttle");
        check(binding.getStepped("render_distance") == 20, "best video render distance");
    }

    private static void overlayGate() {
        HostConfig config = new HostConfig();
        PerfSampler sampler = new PerfSampler(10, System::nanoTime,
                () -> 0.25, () -> new long[]{50, 100});
        OverlayGate gate = new OverlayGate(config, sampler);
        check(gate.onFrame().isEmpty(), "overlay off by default, no reading");
        new SettingsBinding(config).setToggle("perf_overlay", true);
        sampler.recordFrameDuration(16_666_667L);
        var reading = gate.onFrame();
        check(reading.isPresent(), "overlay on yields reading");
        check(reading.get().ramUsedBytes() == 50 && reading.get().ramMaxBytes() == 100,
                "overlay reading carries RAM used/max");
        check(Math.abs(reading.get().cpuPercent() - 25.0) < 0.001,
                "overlay reading carries CPU percent");
    }

    private static void pipelineEndToEnd() throws Exception {
        HostConfig config = new HostConfig();
        SettingsBinding binding = new SettingsBinding(config);
        binding.setStepped("render_distance", 2);
        BakeCrew crew = new BakeCrew(snapshot ->
                new BakePayload(new byte[128], 1));
        crew.start();
        FakePort port = new FakePort();
        FakeBridge bridge = new FakeBridge();
        TerrainDrawLoop loop = new TerrainDrawLoop(port,
                new GlFailureGate(message -> { }));
        RenderPipeline pipeline = new RenderPipeline(config, crew,
                section -> () -> snapshot(new SectionRef(
                        section.sx(), section.sy(), section.sz())),
                section -> PortalMask.OPEN,
                new SectionVault(RenderPipeline.DEFAULT_VAULT_BYTES),
                new ArenaAllocator(1024 * 1024), bridge, 1, loop);
        SectionAddress camera = new SectionAddress(0, 0, 0);

        RenderPipeline.FrameResult result = null;
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            result = pipeline.frame(camera, hugeFrustum(), frame());
            if (result.quadsDrawn() > 0) {
                break;
            }
            Thread.sleep(10);
        }
        check(result != null && result.visibleSections() > 0, "pipeline sees sections");
        check(result != null && result.quadsDrawn() > 0,
                "pipeline bakes, installs, uploads and draws end-to-end");
        check(bridge.writes > 0 && bridge.bytesWritten % 128 == 0,
                "uploads went through bridge in payload units");
        check(pipeline.counters().meshed() > 0, "meshed counter moves");
        check(port.drawn.stream().allMatch(e -> e.quadCount() == 1),
                "per-section entries drawn");

        // Invalidate + reset must not throw and must free arena.
        pipeline.invalidate(camera);
        pipeline.resetWorld();
        RenderPipeline.FrameResult afterReset =
                pipeline.frame(camera, hugeFrustum(), frame());
        check(afterReset.visibleSections() > 0, "pipeline recovers after reset");

        // Renderer disabled: fail-open, no draw calls.
        int drawnBefore = port.drawn.size();
        config.settings().enabled = false; // lane 1: edit the one schema, renderer() is a view
        RenderPipeline.FrameResult disabled =
                pipeline.frame(camera, hugeFrustum(), frame());
        check(disabled.outcome() == TerrainDrawLoop.DrawOutcome.FELL_BACK,
                "disabled renderer falls back");
        check(port.drawn.size() == drawnBefore, "disabled renderer draws nothing");
        config.settings().enabled = true;

        // GL failure: gate trips, fallback reported, no throw.
        port.fail = true;
        RenderPipeline.FrameResult glFail =
                pipeline.frame(camera, hugeFrustum(), frame());
        check(glFail.outcome() == TerrainDrawLoop.DrawOutcome.FELL_BACK,
                "GL failure falls back cleanly");
        check(pipeline.counters().fallbacks() >= 2, "fallbacks counted");

        pipeline.close();
        crew.close();
    }
}
