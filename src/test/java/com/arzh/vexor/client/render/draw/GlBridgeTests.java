package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-Java harness for the GL bridge part: draw-loop range/origin
 * handling and buffer accounting, all against a fake port — no GL context.
 * Run: java -cp <classes> com.arzh.vexor.client.render.draw.GlBridgeTests
 */
public final class GlBridgeTests {

    private static int checks;

    public static void main(String[] args) {
        perSectionOriginsAndPassOrder();
        mergedRangesNeverCrossOrigins();
        failOpenTripsOnceAndSticks();
        endFrameRestoreFailureAlsoFailsOpen();
        emptyBatchAndTrippedGate();
        bufferAccounting();
        indexPattern();
        System.out.println("GlBridgeTests: all " + checks + " checks passed");
    }

    // ---- fake port ----

    private static final class RecordingPort implements TerrainGlPort {
        final List<String> events = new ArrayList<>();
        final List<float[]> origins = new ArrayList<>();
        int failOnDrawNumber = -1; // 1-based; -1 = never
        boolean failOnEndFrame;
        private int draws;

        @Override
        public void beginFrame(FrameState frame) {
            events.add("beginFrame");
        }

        @Override
        public void beginPass(SurfaceKind kind, FrameState frame) {
            events.add("pass:" + kind);
        }

        @Override
        public void drawSection(DrawBatch.DrawEntry entry, float[] originMinusCamera) {
            draws++;
            if (draws == failOnDrawNumber) {
                throw new GlDrawException("simulated GL error 0x505 at draw");
            }
            events.add("draw:" + entry.section() + ":" + entry.kind());
            origins.add(originMinusCamera.clone());
        }

        @Override
        public void endFrame() {
            events.add("endFrame");
            if (failOnEndFrame) {
                throw new GlDrawException("simulated restore failure");
            }
        }
    }

    private static FrameState frameAt(double x, double y, double z) {
        return new FrameState(x, y, z, new float[16], 7, 0.5f,
                new float[]{1f, 1f, 1f}, new float[]{0f, 0f, 0f}, 64f, 192f);
    }

    // ---- draw loop ----

    private static void perSectionOriginsAndPassOrder() {
        RecordingPort port = new RecordingPort();
        List<String> logs = new ArrayList<>();
        TerrainDrawLoop loop = new TerrainDrawLoop(port, new GlFailureGate(logs::add));

        int quad = QuadVertexLayout.QUAD_BYTES;
        SectionAddress near = new SectionAddress(1, 2, 3);
        SectionAddress far = new SectionAddress(100000, 4, -100000);
        DrawBatch batch = new DrawBatch();
        // Added out of pass order; near/far opaque ranges touch in the arena.
        batch.add(new DrawBatch.DrawEntry(far, SurfaceKind.TRANSLUCENT, 6 * quad, 1));
        batch.add(new DrawBatch.DrawEntry(near, SurfaceKind.OPAQUE, 0, 2));
        batch.add(new DrawBatch.DrawEntry(far, SurfaceKind.OPAQUE, 2 * quad, 2));
        batch.add(new DrawBatch.DrawEntry(near, SurfaceKind.CUTOUT, 4 * quad, 2));

        // Camera at (16.5, 32.25, 48.75): near origin (16,32,48) is just
        // behind/below it; far origin is (1600000, 64, -1600000).
        TerrainDrawLoop.FrameReport report = loop.drawFrame(batch, frameAt(16.5, 32.25, 48.75));

        check(report.outcome() == TerrainDrawLoop.DrawOutcome.DREW, "frame drew");
        check(report.sectionsDrawn() == 4 && report.quadsDrawn() == 7,
                "all 4 section entries drawn individually, 7 quads");
        check(port.events.equals(List.of(
                        "beginFrame",
                        "pass:OPAQUE",
                        "draw:" + near + ":OPAQUE",
                        "draw:" + far + ":OPAQUE",
                        "pass:CUTOUT",
                        "draw:" + near + ":CUTOUT",
                        "pass:TRANSLUCENT",
                        "draw:" + far + ":TRANSLUCENT",
                        "endFrame")),
                "pass order opaque<cutout<translucent, per-section draws, got " + port.events);

        // Origin uniform per section, exact: near then far then near then far.
        checkOrigin(port.origins.get(0), -0.5f, -0.25f, -0.75f, "near opaque origin");
        checkOrigin(port.origins.get(1),
                1600000f - 16.5f, 64f - 32.25f, -1600000f - 48.75f, "far opaque origin");
        checkOrigin(port.origins.get(2), -0.5f, -0.25f, -0.75f, "near cutout origin repeats");
        checkOrigin(port.origins.get(3),
                1600000f - 16.5f, 64f - 32.25f, -1600000f - 48.75f, "far translucent origin");
        check(logs.isEmpty(), "no failure logged on healthy frame");
    }

    private static void mergedRangesNeverCrossOrigins() {
        int quad = QuadVertexLayout.QUAD_BYTES;
        SectionAddress a = new SectionAddress(0, 0, 0);
        SectionAddress b = new SectionAddress(1, 0, 0);
        DrawBatch batch = new DrawBatch();
        batch.add(new DrawBatch.DrawEntry(a, SurfaceKind.OPAQUE, 0, 2));
        batch.add(new DrawBatch.DrawEntry(a, SurfaceKind.OPAQUE, 2 * quad, 1)); // touches, same section
        batch.add(new DrawBatch.DrawEntry(b, SurfaceKind.OPAQUE, 3 * quad, 2)); // touches, other section
        batch.add(new DrawBatch.DrawEntry(b, SurfaceKind.CUTOUT, 5 * quad, 1)); // touches, other kind

        List<DrawBatch.DrawRange> ranges = batch.mergedRanges();
        check(ranges.size() == 3, "merge only within section+kind, got " + ranges.size());
        check(ranges.get(0).section().equals(a) && ranges.get(0).quadCount() == 3
                        && ranges.get(0).firstVertex() == 0,
                "same-section contiguous entries merge with section kept");
        check(ranges.get(1).section().equals(b) && ranges.get(1).quadCount() == 2
                        && ranges.get(1).firstVertex() == 12,
                "cross-section neighbour stays its own range");
        check(ranges.get(2).section().equals(b) && ranges.get(2).kind() == SurfaceKind.CUTOUT,
                "kind boundary not merged");
    }

    private static void failOpenTripsOnceAndSticks() {
        RecordingPort port = new RecordingPort();
        port.failOnDrawNumber = 2;
        List<String> logs = new ArrayList<>();
        GlFailureGate gate = new GlFailureGate(logs::add);
        TerrainDrawLoop loop = new TerrainDrawLoop(port, gate);

        int quad = QuadVertexLayout.QUAD_BYTES;
        DrawBatch batch = new DrawBatch();
        batch.add(new DrawBatch.DrawEntry(new SectionAddress(0, 0, 0), SurfaceKind.OPAQUE, 0, 1));
        batch.add(new DrawBatch.DrawEntry(new SectionAddress(1, 0, 0), SurfaceKind.OPAQUE, quad, 1));
        batch.add(new DrawBatch.DrawEntry(new SectionAddress(2, 0, 0), SurfaceKind.OPAQUE, 2 * quad, 1));

        TerrainDrawLoop.FrameReport first = loop.drawFrame(batch, frameAt(0, 0, 0));
        check(first.outcome() == TerrainDrawLoop.DrawOutcome.FELL_BACK,
                "mid-frame GL error falls back, does not throw");
        check(first.sectionsDrawn() == 1, "sections before the failure are reported");
        check(gate.isTripped() && logs.size() == 1, "gate tripped, logged exactly once");
        check(port.events.contains("endFrame"), "state restore attempted after failure");

        int eventsAfterFailure = port.events.size();
        TerrainDrawLoop.FrameReport second = loop.drawFrame(batch, frameAt(0, 0, 0));
        check(second.outcome() == TerrainDrawLoop.DrawOutcome.FELL_BACK
                        && second.sectionsDrawn() == 0,
                "tripped gate short-circuits later frames");
        check(port.events.size() == eventsAfterFailure,
                "port untouched while gate tripped");
        check(logs.size() == 1, "still only one log line");

        gate.reset();
        port.failOnDrawNumber = -1;
        TerrainDrawLoop.FrameReport third = loop.drawFrame(batch, frameAt(0, 0, 0));
        check(third.outcome() == TerrainDrawLoop.DrawOutcome.DREW && third.sectionsDrawn() == 3,
                "explicit reset re-arms drawing");
    }

    private static void endFrameRestoreFailureAlsoFailsOpen() {
        RecordingPort port = new RecordingPort();
        port.failOnEndFrame = true;
        List<String> logs = new ArrayList<>();
        TerrainDrawLoop loop = new TerrainDrawLoop(port, new GlFailureGate(logs::add));
        DrawBatch batch = new DrawBatch();
        batch.add(new DrawBatch.DrawEntry(
                new SectionAddress(0, 0, 0), SurfaceKind.OPAQUE, 0, 1));

        TerrainDrawLoop.FrameReport report = loop.drawFrame(batch, frameAt(0, 0, 0));
        check(report.outcome() == TerrainDrawLoop.DrawOutcome.FELL_BACK,
                "restore failure reported as fallback, not thrown");
        check(logs.size() == 1, "restore failure logged once");
    }

    private static void emptyBatchAndTrippedGate() {
        RecordingPort port = new RecordingPort();
        TerrainDrawLoop loop = new TerrainDrawLoop(port, new GlFailureGate(msg -> { }));
        TerrainDrawLoop.FrameReport report = loop.drawFrame(new DrawBatch(), frameAt(0, 0, 0));
        check(report.outcome() == TerrainDrawLoop.DrawOutcome.NOTHING_TO_DRAW,
                "empty batch is not a fallback");
        check(port.events.isEmpty(), "empty batch touches no GL");
    }

    // ---- buffer accounting ----

    private static void bufferAccounting() {
        BufferLedger ledger = new BufferLedger();
        check(ledger.indexCapacityFor(0) == BufferLedger.INITIAL_INDEX_QUADS,
                "initial index capacity");
        check(ledger.indexCapacityFor(1024) == 1024, "exact fit does not grow");
        check(ledger.indexCapacityFor(1025) == 2048, "one over doubles");
        check(ledger.indexCapacityFor(100_000) == 131072, "doubling reaches 100k quads");

        ledger.recordIndexCapacity(2048);
        check(!ledger.indexGrowthNeeded(2048) && ledger.indexGrowthNeeded(2049),
                "growth needed only past capacity");
        check(ledger.indexCapacityBytes() == 2048 * 6 * 4, "index bytes = quads*6*4");

        check(ledger.shouldOrphanBeforeWrite(4096, 4096), "whole-buffer rewrite orphans");
        check(!ledger.shouldOrphanBeforeWrite(4096, 128), "partial write never orphans");
        check(!ledger.shouldOrphanBeforeWrite(4096, 4095), "nearly-whole still partial");

        ledger.recordVertexCapacity(1 << 20);
        ledger.recordUpload(4096, true);
        ledger.recordUpload(128, false);
        ledger.recordOrphan();
        ledger.recordDraw(10);
        ledger.recordDraw(5);
        check(ledger.vertexCapacityBytes() == (1 << 20), "vertex capacity recorded");
        check(ledger.uploadCalls() == 2 && ledger.bytesUploaded() == 4224,
                "upload accounting exact");
        check(ledger.orphanCount() == 2, "orphans counted (upload + respec)");
        check(ledger.drawCalls() == 2 && ledger.quadsDrawn() == 15, "draw accounting exact");
    }

    private static void indexPattern() {
        int[] expectedFirstTwoQuads = {0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7};
        for (int i = 0; i < expectedFirstTwoQuads.length; i++) {
            check(QuadIndexPattern.indexAt(i) == expectedFirstTwoQuads[i],
                    "pattern index " + i);
        }
        ByteBuffer bytes = QuadIndexPattern.buildIndexBytes(3);
        check(bytes.capacity() == 3 * 6 * 4, "index bytes sized quads*6*4");
        check(bytes.getInt(0) == 0 && bytes.getInt(4) == 1 && bytes.getInt(8) == 2
                        && bytes.getInt(12) == 0 && bytes.getInt(16) == 2 && bytes.getInt(20) == 3,
                "first quad indices little-endian in buffer");
        check(bytes.getInt(17 * 4) == 11, "last index of third quad is vertex 11");
    }

    // ---- harness ----

    private static void checkOrigin(float[] actual, float x, float y, float z, String label) {
        check(actual.length == 3
                        && Math.abs(actual[0] - x) < 1e-3
                        && Math.abs(actual[1] - y) < 1e-3
                        && Math.abs(actual[2] - z) < 1e-3,
                label + " expected (" + x + "," + y + "," + z + ") got ("
                        + actual[0] + "," + actual[1] + "," + actual[2] + ")");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
