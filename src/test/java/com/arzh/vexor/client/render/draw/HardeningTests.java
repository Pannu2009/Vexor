package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.LocalQuad;
import com.arzh.vexor.client.render.core.SurfaceKind;

import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Edge-case tests added in the 2026-12-26 hardening pass. Plain harness. */
public final class HardeningTests {

    private static int checks;

    public static void main(String[] args) throws Exception {
        emptyBatch();
        concurrentGateTripsLogOnce();
        ledgerGuards();
        localQuadBoundaries();
        normalScaleAgreement();
        System.out.println("HardeningTests: all " + checks + " checks passed");
    }

    private static void emptyBatch() {
        DrawBatch batch = new DrawBatch();
        check(batch.entryCount() == 0, "empty batch entry count");
        check(batch.totalQuads() == 0, "empty batch quad count");
        check(batch.orderedEntries().isEmpty(), "empty batch ordered entries");
        check(batch.mergedRanges().isEmpty(), "empty batch merged ranges");
        batch.clear();
        check(batch.entryCount() == 0, "clearing empty batch is harmless");
    }

    private static void concurrentGateTripsLogOnce() throws Exception {
        AtomicInteger logs = new AtomicInteger();
        AtomicInteger firstTrips = new AtomicInteger();
        GlFailureGate gate = new GlFailureGate(message -> logs.incrementAndGet());
        int threads = 16;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    go.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (gate.trip("concurrent failure")) {
                    firstTrips.incrementAndGet();
                }
            });
        }
        ready.await();
        go.countDown();
        pool.shutdown();
        check(pool.awaitTermination(10, TimeUnit.SECONDS), "gate threads finish");
        check(firstTrips.get() == 1, "exactly one concurrent trip wins");
        check(logs.get() == 1, "concurrent trips log exactly once");
        check(gate.isTripped(), "gate stays tripped");
        gate.reset();
        check(!gate.isTripped() && gate.tripReason() == null, "reset re-arms gate");
    }

    private static void ledgerGuards() {
        BufferLedger ledger = new BufferLedger();
        check(ledger.indexCapacityFor(0) == BufferLedger.INITIAL_INDEX_QUADS,
                "zero quads still yields initial capacity");
        check(!ledger.indexGrowthNeeded(0), "zero quads need no growth");
        expectIllegal(() -> ledger.indexCapacityFor(-1), "negative quad count rejected");
        expectIllegal(() -> ledger.indexCapacityFor(Integer.MAX_VALUE),
                "overflowing quad count rejected, not wrapped");
        expectIllegal(() -> ledger.shouldOrphanBeforeWrite(0, 1), "zero capacity rejected");
        expectIllegal(() -> ledger.shouldOrphanBeforeWrite(10, 0), "zero write rejected");
        expectIllegal(() -> ledger.recordUpload(-1, false), "negative upload rejected");
        expectIllegal(() -> ledger.recordDraw(-1), "negative draw rejected");
        expectIllegal(() -> ledger.recordVertexCapacity(-1), "negative capacity rejected");
        expectIllegal(() -> ledger.recordIndexCapacity(-1), "negative index capacity rejected");
        check(ledger.uploadCalls() == 0 && ledger.drawCalls() == 0,
                "rejected records do not pollute counters");
    }

    private static void localQuadBoundaries() {
        float[] atLimits = new float[12];
        for (int i = 0; i < 12; i++) {
            atLimits[i] = (i % 2 == 0) ? LocalQuad.LOCAL_MIN : LocalQuad.LOCAL_MAX;
        }
        LocalQuad quad = new LocalQuad(atLimits, SurfaceKind.OPAQUE);
        check(quad.x(0) == LocalQuad.LOCAL_MIN, "LOCAL_MIN accepted exactly");
        check(quad.y(0) == LocalQuad.LOCAL_MAX, "LOCAL_MAX accepted exactly");
        float[] tooLow = atLimits.clone();
        tooLow[0] = LocalQuad.LOCAL_MIN - 0.001f;
        expectIllegal(() -> new LocalQuad(tooLow, SurfaceKind.OPAQUE), "below LOCAL_MIN rejected");
        float[] tooHigh = atLimits.clone();
        tooHigh[0] = LocalQuad.LOCAL_MAX + 0.001f;
        expectIllegal(() -> new LocalQuad(tooHigh, SurfaceKind.OPAQUE), "above LOCAL_MAX rejected");
        float[] nan = atLimits.clone();
        nan[0] = Float.NaN;
        expectIllegal(() -> new LocalQuad(nan, SurfaceKind.OPAQUE), "NaN coordinate rejected");
    }

    private static void normalScaleAgreement() {
        // Encoder stores round(component * 127) clamped to +/-127; OpenGL
        // signed-normalised attributes decode as value/127 (clamped at -1),
        // so a unit normal must round-trip to exactly 1.0 on both sides.
        LocalQuad quad = new LocalQuad(new float[]{
                0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0}, SurfaceKind.OPAQUE);
        QuadPaint paint = new QuadPaint(new float[8], new int[4], 15, 15,
                0.0f, 1.0f, 0.0f, 0, 0);
        ByteBuffer buffer = QuadVertexLayout.encodeToBuffer(quad, paint);
        check(buffer.get(QuadVertexLayout.OFFSET_NORMAL + 1) == 127,
                "unit normal encodes to 127, never -128/128");
        QuadVertexLayout.DecodedVertex decoded = QuadVertexLayout.decodeVertex(buffer, 0);
        check(decoded.normalY() == 1.0f, "unit normal decodes to exactly 1.0 (127/127)");
        check(decoded.normalX() == 0.0f && decoded.normalZ() == 0.0f,
                "zero normal components stay zero");
    }

    private static void expectIllegal(Runnable action, String label) {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException | ArithmeticException expected) {
            return;
        }
        throw new AssertionError("FAILED (no exception): " + label);
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
