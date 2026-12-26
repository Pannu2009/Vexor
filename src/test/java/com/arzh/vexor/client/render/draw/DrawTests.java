package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.LocalQuad;
import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;

/**
 * Plain-Java tests for the draw module: no JUnit, no GL, no Minecraft.
 * Run: java -cp <classes> com.arzh.vexor.client.render.draw.DrawTests
 * Exits non-zero on the first failure.
 */
public final class DrawTests {

    private static int checks;

    public static void main(String[] args) {
        layoutShape();
        encodeDecodeRoundTrip();
        negativeLocalCoordinates();
        farSectionKeepsLocalCoordinates();
        arenaAllocFreeReuse();
        arenaExhaustionFailsOpen();
        uploadRingFenceLifecycle();
        drawBatchOrderingAndMerging();
        System.out.println("DrawTests: all " + checks + " checks passed");
    }

    // ---- layout ----

    private static void layoutShape() {
        check(QuadVertexLayout.STRIDE_BYTES == 32, "stride is 32");
        check(QuadVertexLayout.QUAD_BYTES == 128, "quad is 128 bytes");
        check(QuadVertexLayout.OFFSET_POSITION == 0, "position offset");
        check(QuadVertexLayout.OFFSET_FLAGS == 6, "flags offset");
        check(QuadVertexLayout.OFFSET_UV == 8, "uv offset");
        check(QuadVertexLayout.OFFSET_COLOUR == 16, "colour offset");
        check(QuadVertexLayout.OFFSET_LIGHT == 20, "light offset");
        check(QuadVertexLayout.OFFSET_NORMAL == 24, "normal offset");
        check(QuadVertexLayout.OFFSET_MATERIAL == 27, "material offset");
        check(QuadVertexLayout.OFFSET_RESERVED == 28, "reserved offset");
        check(QuadVertexLayout.OFFSET_RESERVED + 4 == QuadVertexLayout.STRIDE_BYTES,
                "reserved word ends exactly at stride");
    }

    private static LocalQuad sampleQuad() {
        return new LocalQuad(new float[]{
                0.0f, 0.0f, 0.0f,
                1.0f, 0.0f, 0.0f,
                1.0f, 1.0f, 0.0f,
                0.0f, 1.0f, 0.0f}, SurfaceKind.OPAQUE);
    }

    private static QuadPaint samplePaint() {
        return new QuadPaint(
                new float[]{0.25f, 0.5f, 0.75f, 0.5f, 0.75f, 0.875f, 0.25f, 0.875f},
                new int[]{
                        QuadPaint.packColour(255, 0, 0, 255),
                        QuadPaint.packColour(0, 255, 0, 255),
                        QuadPaint.packColour(0, 0, 255, 128),
                        QuadPaint.packColour(10, 20, 30, 40)},
                11, 15,
                0.0f, 0.0f, 1.0f,
                7,
                QuadPaint.FLAG_TWO_SIDED | QuadPaint.FLAG_PRESHADED);
    }

    private static void encodeDecodeRoundTrip() {
        ByteBuffer buffer = QuadVertexLayout.encodeToBuffer(sampleQuad(), samplePaint());
        QuadVertexLayout.DecodedVertex v2 = QuadVertexLayout.decodeVertex(buffer, 2 * 32);
        check(v2.x() == 1.0f && v2.y() == 1.0f && v2.z() == 0.0f, "v2 position round-trips");
        check(v2.u() == 0.75f && v2.v() == 0.875f, "v2 uv round-trips");
        check(v2.colour() == QuadPaint.packColour(0, 0, 255, 128), "v2 colour round-trips");
        check(v2.blockLight() == 11 && v2.skyLight() == 15, "light levels round-trip");
        check(v2.normalZ() == 1.0f && v2.normalX() == 0.0f, "normal round-trips");
        check(v2.materialIndex() == 7, "material round-trips");
        check(v2.flags() == (QuadPaint.FLAG_TWO_SIDED | QuadPaint.FLAG_PRESHADED),
                "flags round-trip");
        check(buffer.getInt(2 * 32 + QuadVertexLayout.OFFSET_RESERVED) == 0,
                "reserved word written as zero");

        // 1/16-block grid coordinates must be exact in 1/256 fixed point.
        LocalQuad gridQuad = new LocalQuad(new float[]{
                0.0625f, 0.1875f, 15.9375f,
                0.0f, 0.0f, 0.0f,
                16.0f, 16.0f, 16.0f,
                3.5f, 2.25f, 1.125f}, SurfaceKind.CUTOUT);
        ByteBuffer grid = QuadVertexLayout.encodeToBuffer(gridQuad, samplePaint());
        QuadVertexLayout.DecodedVertex g0 = QuadVertexLayout.decodeVertex(grid, 0);
        check(g0.x() == 0.0625f && g0.y() == 0.1875f && g0.z() == 15.9375f,
                "1/16-grid coordinates exact");
        QuadVertexLayout.DecodedVertex g2 = QuadVertexLayout.decodeVertex(grid, 2 * 32);
        check(g2.x() == 16.0f && g2.y() == 16.0f && g2.z() == 16.0f,
                "section-corner coordinate exact");
    }

    private static void negativeLocalCoordinates() {
        // Model overhang: negative local coords must survive, not clamp to 0.
        LocalQuad overhang = new LocalQuad(new float[]{
                -0.5f, -1.25f, -0.0625f,
                0.5f, -1.25f, -0.0625f,
                0.5f, 0.0f, -0.0625f,
                -0.5f, 0.0f, -0.0625f}, SurfaceKind.OPAQUE);
        ByteBuffer buffer = QuadVertexLayout.encodeToBuffer(overhang, samplePaint());
        QuadVertexLayout.DecodedVertex v0 = QuadVertexLayout.decodeVertex(buffer, 0);
        check(v0.x() == -0.5f && v0.y() == -1.25f && v0.z() == -0.0625f,
                "negative local coordinates round-trip exactly");
    }

    // ---- coordinate rule ----

    private static void farSectionKeepsLocalCoordinates() {
        LocalQuad quad = sampleQuad();
        ByteBuffer encoded = QuadVertexLayout.encodeToBuffer(quad, samplePaint());

        // Encoding has no origin input at all: bytes are pure local geometry.
        QuadVertexLayout.DecodedVertex v1 = QuadVertexLayout.decodeVertex(encoded, 32);
        check(v1.x() == 1.0f && v1.y() == 0.0f, "encoded bytes carry local coords only");

        // A section ~1.6M blocks out: place() applies origin exactly once,
        // camera-relative, and the quad itself is untouched.
        SectionAddress far = new SectionAddress(100_000, 4, -100_000);
        SectionTransform transform = new SectionTransform(far);
        double camX = 1_600_000.5, camY = 70.0, camZ = -1_600_000.25;
        float[] placed = transform.place(quad, camX, camY, camZ);
        // origin = (1_600_000, 64, -1_600_000); vertex 2 local (1,1,0)
        checkClose(placed[6], 1.0 + 1_600_000 - camX, "placed x = local + origin - camera");
        checkClose(placed[7], 1.0 + 64 - camY, "placed y = local + origin - camera");
        checkClose(placed[8], 0.0 - 1_600_000 - camZ, "placed z = local + origin - camera");
        check(quad.x(2) == 1.0f && quad.y(2) == 1.0f, "quad local coords unchanged by place()");

        float[] uniform = transform.originMinusCamera(camX, camY, camZ);
        checkClose(uniform[0], 1_600_000 - camX, "uniform x");
        checkClose(uniform[1], 64 - camY, "uniform y");
        checkClose(uniform[2], -1_600_000 - camZ, "uniform z");

        // Same quad at the origin section encodes byte-identically: the
        // section address cannot influence baked bytes.
        ByteBuffer again = QuadVertexLayout.encodeToBuffer(sampleQuad(), samplePaint());
        check(encoded.equals(again), "encoding is section-independent");
    }

    // ---- arena ----

    private static void arenaAllocFreeReuse() {
        ArenaAllocator arena = new ArenaAllocator(64 * 1024);
        var a = arena.allocate(128);          // rounds to 256 minimum block
        var b = arena.allocate(1000);         // rounds to 1024
        var c = arena.allocate(4096);
        check(!a.isEmpty() && !b.isEmpty() && !c.isEmpty(), "allocations succeed");
        check(a.sizeBytes() == 256, "minimum block rounding");
        check(b.sizeBytes() == 1024, "power-of-two rounding");
        check(a.offsetBytes() != b.offsetBytes() && b.offsetBytes() != c.offsetBytes(),
                "distinct offsets");
        check(arena.usedBytes() == 256 + 1024 + 4096, "used bytes tracked");

        arena.free(b);
        var d = arena.allocate(1000);
        check(!d.isEmpty() && d.offsetBytes() == b.offsetBytes(),
                "freed 1024 block is reused for the next 1024-class request");

        arena.free(a);
        arena.free(c);
        arena.free(d);
        check(arena.usedBytes() == 0, "all freed: used returns to zero (no leak)");
        check(arena.largestAllocatableBytes() == 64 * 1024,
                "buddies coalesce back to one full-capacity block");

        boolean threw = false;
        try {
            arena.free(d);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        check(threw, "double free is rejected");
    }

    private static void arenaExhaustionFailsOpen() {
        ArenaAllocator arena = new ArenaAllocator(1024);
        var whole = arena.allocate(1024);
        check(!whole.isEmpty(), "full-capacity allocation succeeds");
        check(arena.allocate(256).isEmpty(), "exhaustion returns EMPTY, does not throw");
        check(arena.allocate(2048).isEmpty(), "oversize request returns EMPTY");
        arena.free(whole);
        check(!arena.allocate(1024).isEmpty(), "arena usable again after free");
    }

    // ---- upload ring ----

    private static final class FakeBridge implements GlBridge {
        int nextFence = 1;
        boolean fencesComplete;
        int writes;
        long bytesWritten;

        @Override public int makeBuffer(int capacityBytes) { return 42; }
        @Override public void dropBuffer(int buffer) { }
        @Override public void writeBuffer(int buffer, int destinationOffset, ByteBuffer source) {
            writes++;
            bytesWritten += source.remaining();
        }
        @Override public int issueFence() { return nextFence++; }
        @Override public boolean fenceDone(int fenceToken) { return fencesComplete; }
        @Override public void dropFence(int fenceToken) { }
        @Override public void drawQuads(int vertexBuffer, int firstVertex, int quadCount) { }
    }

    private static void uploadRingFenceLifecycle() {
        FakeBridge bridge = new FakeBridge();
        UploadRing ring = new UploadRing(bridge, 2, 4096);

        Optional<UploadRing.UploadSlot> first = ring.acquire();
        Optional<UploadRing.UploadSlot> second = ring.acquire();
        check(first.isPresent() && second.isPresent(), "both slots acquire");
        check(ring.acquire().isEmpty(), "ring full: acquire defers instead of stalling");

        UploadRing.UploadSlot slot = first.get();
        QuadVertexLayout.writeVertexBytes(sampleQuad(), samplePaint(), slot.staging(), 0);
        ring.submit(slot, 42, 0, QuadVertexLayout.QUAD_BYTES);
        check(slot.slotState() == UploadRing.SlotState.IN_FLIGHT, "submitted slot in flight");
        check(bridge.writes == 1 && bridge.bytesWritten == QuadVertexLayout.QUAD_BYTES,
                "bytes copied through bridge exactly once");

        ring.abandon(second.get());
        check(ring.acquire().isPresent(), "abandoned slot reusable immediately");

        bridge.fencesComplete = true;
        check(ring.reapFinished() == 1, "completed fence reaps its slot");
        check(slot.slotState() == UploadRing.SlotState.FREE, "reaped slot is FREE");
    }

    // ---- draw batch ----

    private static void drawBatchOrderingAndMerging() {
        DrawBatch batch = new DrawBatch();
        SectionAddress s = new SectionAddress(0, 0, 0);
        int quad = QuadVertexLayout.QUAD_BYTES;
        // Deliberately added out of pass order; translucent entries first.
        batch.add(new DrawBatch.DrawEntry(s, SurfaceKind.TRANSLUCENT, 10 * quad, 2));
        batch.add(new DrawBatch.DrawEntry(s, SurfaceKind.OPAQUE, 0, 4));
        batch.add(new DrawBatch.DrawEntry(s, SurfaceKind.CUTOUT, 4 * quad, 1));
        batch.add(new DrawBatch.DrawEntry(s, SurfaceKind.OPAQUE, 5 * quad, 3));
        batch.add(new DrawBatch.DrawEntry(s, SurfaceKind.TRANSLUCENT, 12 * quad, 1));

        List<DrawBatch.DrawEntry> ordered = batch.orderedEntries();
        check(ordered.get(0).kind() == SurfaceKind.OPAQUE
                        && ordered.get(1).kind() == SurfaceKind.OPAQUE
                        && ordered.get(2).kind() == SurfaceKind.CUTOUT
                        && ordered.get(3).kind() == SurfaceKind.TRANSLUCENT
                        && ordered.get(4).kind() == SurfaceKind.TRANSLUCENT,
                "pass order opaque < cutout < translucent");
        check(ordered.get(3).arenaOffsetBytes() == 10 * quad,
                "stable within kind: first translucent stays first");

        List<DrawBatch.DrawRange> ranges = batch.mergedRanges();
        // Opaque 0..4 quads and 5..8 are not contiguous (cutout quad between
        // them in the arena), translucent 10..12 and 12..13 touch and merge.
        check(ranges.size() == 4, "contiguous same-kind ranges merge, others do not");
        DrawBatch.DrawRange merged = ranges.get(3);
        check(merged.kind() == SurfaceKind.TRANSLUCENT && merged.quadCount() == 3
                        && merged.firstVertex() == 40,
                "merged translucent range covers 3 quads from vertex 40");
        check(merged.section().equals(s), "merged range carries its section origin identity");
        check(batch.totalQuads() == 11, "total quads counted");

        // Regression: contiguous same-kind entries from DIFFERENT sections
        // must never merge — a merged range carries one origin, and local
        // vertices from the other section would be drawn at the wrong one.
        DrawBatch twoSections = new DrawBatch();
        SectionAddress near = new SectionAddress(0, 0, 0);
        SectionAddress far = new SectionAddress(100000, 4, -100000);
        twoSections.add(new DrawBatch.DrawEntry(near, SurfaceKind.OPAQUE, 0, 2));
        twoSections.add(new DrawBatch.DrawEntry(far, SurfaceKind.OPAQUE, 2 * quad, 2));
        List<DrawBatch.DrawRange> split = twoSections.mergedRanges();
        check(split.size() == 2, "contiguous ranges never merge across section origins");
        check(split.get(0).section().equals(near) && split.get(1).section().equals(far),
                "each range keeps its own section");
    }

    // ---- harness ----

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }

    private static void checkClose(double actual, double expected, String label) {
        checks++;
        if (Math.abs(actual - expected) > 1e-3) {
            throw new AssertionError("FAILED: " + label + " expected " + expected + " got " + actual);
        }
    }
}
