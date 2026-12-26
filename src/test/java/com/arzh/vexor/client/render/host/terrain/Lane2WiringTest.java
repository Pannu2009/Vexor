package com.arzh.vexor.client.render.host.terrain;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.draw.FrameState;
import com.arzh.vexor.client.render.host.gl.DrawExecutor;
import com.arzh.vexor.client.render.host.gl.FakeGlBridge;
import com.arzh.vexor.client.render.host.lifecycle.FailOpenGuard;
import com.arzh.vexor.client.render.host.lifecycle.RendererOwnership;
import com.arzh.vexor.client.render.host.snapshot.ArraySectionData;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.sight.FrustumPlanes;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lane 2 wiring harness (pure Java, FakeGlBridge). Covers: observation
 * never draws, draw-attempt draws kind-grouped ranges in pass order,
 * atlas gate and Majium/Sodium XOR block drawing, guard trip falls back
 * to vanilla ownership, fingerprint polling detects a block change and
 * re-bakes. Run via lanes/lane2/run-lane2-tests.sh.
 */
public final class Lane2WiringTest {

    private static int failures;

    private static void check(boolean condition, String label) {
        if (condition) {
            System.out.println("ok - " + label);
        } else {
            failures++;
            System.out.println("FAIL - " + label);
        }
    }

    /** Fake GL port over the tree's FakeGlBridge, recording pass order. */
    private static final class FakePort implements TerrainGlFramePort {
        final FakeGlBridge bridge = new FakeGlBridge();
        final List<SurfaceKind> passes = new ArrayList<>();
        final AtomicBoolean failDraws = new AtomicBoolean();
        int begins;
        int ends;

        @Override
        public Optional<String> drawBlockReason() {
            return Optional.empty();
        }

        @Override
        public void beginFrame(FrameState frame) {
            begins++;
        }

        @Override
        public void endFrame() {
            ends++;
        }

        @Override
        public DrawExecutor.OriginSetter originSetter() {
            return (transform, x, y, z) -> {
            };
        }

        @Override
        public DrawExecutor.PassListener passListener() {
            return passes::add;
        }

        @Override
        public int makeBuffer(int capacityBytes) {
            return bridge.makeBuffer(capacityBytes);
        }

        @Override
        public void dropBuffer(int buffer) {
            bridge.dropBuffer(buffer);
        }

        @Override
        public void writeBuffer(int buffer, int offset, ByteBuffer source) {
            bridge.writeBuffer(buffer, offset, source);
        }

        @Override
        public int issueFence() {
            return bridge.issueFence();
        }

        @Override
        public boolean fenceDone(int token) {
            return bridge.fenceDone(token);
        }

        @Override
        public void dropFence(int token) {
            bridge.dropFence(token);
        }

        @Override
        public void drawQuads(int buffer, int firstVertex, int quadCount) {
            if (failDraws.get()) {
                throw new RuntimeException("fake GL failure");
            }
            bridge.drawQuads(buffer, firstVertex, quadCount);
        }
    }

    /** Mutable fake world: one section with stone floor, glass, water. */
    private static final class FakeWorld {
        volatile boolean extraBlock;

        SectionData snapshot(SectionAddress section) {
            ArraySectionData.SectionBuilder builder =
                    ArraySectionData.builder();
            if (section.equals(new SectionAddress(0, 0, 0))) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        builder.set(x, 0, z,
                                CellView.opaque(1, 0, 15));
                    }
                }
                builder.set(4, 1, 4,
                        CellView.translucent(2, 0xFFFFFFFF, 0, 15));
                builder.set(6, 1, 6,
                        CellView.fluid(3, 8, 0xFF3F76E4, 0, 15));
                if (extraBlock) {
                    builder.set(8, 1, 8, CellView.opaque(1, 0, 15));
                }
            }
            return builder.build(section);
        }
    }

    private static FrameState frameState() {
        float[] identity = new float[16];
        identity[0] = identity[5] = identity[10] = identity[15] = 1.0f;
        return new FrameState(8, 8, 8, identity, 7, 0.5f,
                new float[]{1, 1, 1}, new float[]{0, 0, 0}, 64, 256);
    }

    private static FrustumPlanes openFrustum() {
        // Degenerate/identity matrix: sectionVisible must not cull the
        // origin section for this harness; use a huge box frustum via
        // a scaled identity (near plane at z=-1 in clip space).
        float[] m = new float[16];
        m[0] = m[5] = m[10] = 0.001f;
        m[15] = 1.0f;
        return FrustumPlanes.fromViewProjection(m);
    }

    private static TerrainCoordinator.FrameReport runUntil(
            TerrainCoordinator coordinator, int maxFrames,
            java.util.function.Predicate<TerrainCoordinator.FrameReport> done)
            throws InterruptedException {
        TerrainCoordinator.FrameReport report = null;
        for (int i = 0; i < maxFrames; i++) {
            report = coordinator.frame(new SectionAddress(0, 0, 0),
                    openFrustum(), frameState());
            if (done.test(report)) {
                return report;
            }
            Thread.sleep(5);
        }
        return report;
    }

    public static void main(String[] args) throws Exception {
        FakeWorld world = new FakeWorld();
        FakePort port = new FakePort();
        AtomicBoolean otherPresent = new AtomicBoolean();

        TerrainWiringConfig config = new TerrainWiringConfig();
        config.maxRadiusSections = 1;
        config.snapshotsPerFrame = 8;
        config.dirtyPollPerFrame = 4;
        config.workerThreads = 2;

        VexorSettings settings = new VexorSettings();
        settings.renderDistanceSections = 1;
        RendererOwnership ownership = new RendererOwnership(settings,
                otherPresent::get);
        FailOpenGuard guard = new FailOpenGuard(ownership);
        TerrainCoordinator.Log log = new TerrainCoordinator.Log() {
            @Override
            public void info(String message) {
                System.out.println("log: " + message);
            }

            @Override
            public void warn(String message, Throwable error) {
                System.out.println("log-warn: " + message + " " + error);
            }
        };

        try (TerrainCoordinator coordinator = new TerrainCoordinator(
                config, settings, ownership, guard, otherPresent::get,
                world::snapshot, port, log)) {

            // 1. Observation (default): pipeline fills, plan exists,
            //    zero GL draws, ownership never claimed.
            TerrainCoordinator.FrameReport report = runUntil(coordinator,
                    200, r -> r.residentSections() > 0
                            && r.plannedQuads() == 0
                            && coordinator.counters().meshed() > 0);
            // Observation without observeUpload plans no uploaded ranges;
            // run a few more frames to let installs settle.
            for (int i = 0; i < 10; i++) {
                report = coordinator.frame(new SectionAddress(0, 0, 0),
                        openFrustum(), frameState());
                Thread.sleep(5);
            }
            check(coordinator.counters().meshed() > 0,
                    "observation meshes sections");
            check(port.bridge.drawCalls().isEmpty(),
                    "observation issues no GL draws");
            check(!ownership.isVexorActive(),
                    "observation does not claim ownership");
            check(report.drawBlockReason() != null
                            && report.drawBlockReason().contains("observation"),
                    "observation block reason named");

            // 1b. Observation + observeUpload: planner sees real arena
            //     ranges, still zero draws.
            config.observeUpload = true;
            report = runUntil(coordinator, 200, r -> r.plannedQuads() > 0);
            check(report.plannedQuads() > 0 && report.plannedCommands() > 0,
                    "observation+upload plans commands/quads");
            check(port.bridge.drawCalls().isEmpty(),
                    "observation+upload still draws nothing");
            config.observeUpload = false;

            // 2. Draw-attempt but atlas required (default): blocked.
            config.mode = TerrainMode.DRAW_ATTEMPT;
            report = coordinator.frame(new SectionAddress(0, 0, 0),
                    openFrustum(), frameState());
            check(report.outcome() != TerrainCoordinator.Outcome.DREW
                            && report.drawBlockReason() != null
                            && report.drawBlockReason().contains("atlas"),
                    "draw-attempt blocked by atlas gate by default");
            check(port.bridge.drawCalls().isEmpty(),
                    "atlas-blocked frame draws nothing");

            // 3. Explicit unit-UV debug opt-in: draws, pass order
            //    opaque before translucent, begin/end paired.
            config.atlasPolicy = AtlasGate.Policy.ALLOW_UNIT_UV_DEBUG;
            report = runUntil(coordinator, 200,
                    r -> r.outcome() == TerrainCoordinator.Outcome.DREW);
            check(report.outcome() == TerrainCoordinator.Outcome.DREW,
                    "draw-attempt draws after atlas debug opt-in");
            check(!port.bridge.drawCalls().isEmpty(),
                    "GL draw calls issued");
            check(ownership.isVexorActive(),
                    "ownership claimed for draw-attempt");
            check(port.begins == port.ends && port.begins > 0,
                    "begin/end frame paired");
            int opaqueAt = port.passes.indexOf(SurfaceKind.OPAQUE);
            int translucentAt = port.passes.indexOf(SurfaceKind.TRANSLUCENT);
            check(opaqueAt >= 0 && translucentAt > opaqueAt,
                    "pass order opaque before translucent: " + port.passes);

            // 4. XOR: another renderer appears -> instant stand-down.
            int drawsBefore = port.bridge.drawCalls().size();
            otherPresent.set(true);
            report = coordinator.frame(new SectionAddress(0, 0, 0),
                    openFrustum(), frameState());
            check(report.outcome() != TerrainCoordinator.Outcome.DREW
                            && port.bridge.drawCalls().size() == drawsBefore,
                    "other renderer present blocks draw same frame");
            check(!ownership.isVexorActive(),
                    "ownership relinquished on XOR");
            otherPresent.set(false);

            // 5. Fingerprint polling detects a block change, re-bakes.
            long meshedBefore = coordinator.counters().meshed();
            world.extraBlock = true;
            runUntil(coordinator, 300,
                    r -> coordinator.counters().dirtyDetected() > 0
                            && coordinator.counters().meshed() > meshedBefore);
            check(coordinator.counters().dirtyDetected() > 0,
                    "dirty poll detected block change");
            check(coordinator.counters().meshed() > meshedBefore,
                    "dirty section re-baked");

            // 6. GL failure: guard trips, ownership back to vanilla,
            //    next frame blocked without drawing.
            port.failDraws.set(true);
            report = runUntil(coordinator, 200,
                    r -> r.outcome() == TerrainCoordinator.Outcome.FELL_BACK);
            check(report.outcome() == TerrainCoordinator.Outcome.FELL_BACK,
                    "GL failure falls back");
            check(guard.isTripped(), "fail-open guard tripped");
            check(!ownership.isVexorActive(),
                    "ownership vanilla after guard trip");
            check(port.begins == port.ends,
                    "endFrame still paired after draw failure");
            drawsBefore = port.bridge.drawCalls().size();
            report = coordinator.frame(new SectionAddress(0, 0, 0),
                    openFrustum(), frameState());
            check(report.outcome() != TerrainCoordinator.Outcome.DREW
                            && port.bridge.drawCalls().size() == drawsBefore,
                    "tripped guard blocks later draws");
        }

        // Config parsing defaults are the safe ones.
        TerrainWiringConfig defaults = new TerrainWiringConfig();
        check(defaults.mode == TerrainMode.OBSERVATION,
                "default mode observation");
        check(defaults.atlasPolicy == AtlasGate.Policy.REQUIRE_ATLAS_UV,
                "default atlas policy requires atlas UVs");
        check(TerrainMode.parse("nonsense") == TerrainMode.OBSERVATION,
                "malformed mode parses to observation");
        check(OtherRenderers.anyPresent(id -> id.equals("sodium")),
                "XOR list contains sodium");
        check(OtherRenderers.anyPresent(id -> id.equals("majium")),
                "XOR list contains majium");

        if (failures > 0) {
            System.out.println("FAIL " + failures + " check(s)");
            System.exit(1);
        }
        System.out.println("ALL PASS");
    }
}
