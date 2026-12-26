package com.arzh.vexor.client.render.textbatch;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Plain-Java test harness (no framework) for the lane-7 wiring session.
 * Run: java -cp <classes> com.arzh.vexor.client.render.textbatch.TextBatchSessionTests
 */
public final class TextBatchSessionTests {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    private static final class RecordingSink implements GlyphSink {
        final List<String> events = new ArrayList<>();
        boolean throwOnRun;

        @Override
        public void drawRun(int atlasId, int stateKey, List<GlyphQuad> quads) {
            if (throwOnRun) {
                throw new IllegalStateException("run boom");
            }
            events.add("run " + quads.size());
        }

        @Override
        public void drawOne(GlyphQuad quad) {
            events.add("one " + (int) quad.x0());
        }
    }

    private static GlyphQuad quad(int id) {
        return GlyphQuad.axisAligned(1, 0, id, 0, id + 1, 1,
                0, 0, 1, 1, 0xFFFFFFFF, 15);
    }

    private static void gateSyncAndFlushPoints() {
        RecordingSink sink = new RecordingSink();
        AtomicBoolean enabled = new AtomicBoolean(true);
        TextBatchSession s = new TextBatchSession(sink, enabled::get, m -> { });
        s.submit(quad(0));
        s.submit(quad(1));
        s.flushAfterGui();
        check(sink.events.equals(List.of("run 2")), "gui flush draws run: " + sink.events);
        enabled.set(false);
        s.submit(quad(2));
        check(sink.events.equals(List.of("run 2", "one 2")), "gate off = immediate");
        enabled.set(true);
        s.submit(quad(3));
        s.flushAfterLevel();
        s.endFrame(); // empty: safety net, no extra draw
        check(sink.events.equals(List.of("run 2", "one 2", "run 1")),
                "level flush + empty frame end: " + sink.events);
        var snap = s.snapshot();
        check(snap.guiFlushes() == 1 && snap.levelFlushes() == 1 && snap.frameEnds() == 1,
                "hook counters");
        check(snap.batch().submitted() == 4 && snap.pendingQuads() == 0, "batch counters");
        check(snap.gateEnabled() && !snap.gateTripped(), "gate state in snapshot");
    }

    private static void settingsFailureFailsOpen() {
        RecordingSink sink = new RecordingSink();
        List<String> logs = new ArrayList<>();
        TextBatchSession s = new TextBatchSession(sink,
                () -> { throw new IllegalStateException("settings boom"); }, logs::add);
        s.submit(quad(0));
        s.submit(quad(1));
        s.endFrame();
        check(sink.events.equals(List.of("one 0", "one 1")),
                "settings failure = immediate, no throw: " + sink.events);
        var snap = s.snapshot();
        check(snap.settingsReadFailures() >= 1, "settings failures counted");
        check(!snap.gateEnabled(), "gate forced off on settings failure");
        check(logs.size() == 1, "settings failure logged once, got " + logs.size());
    }

    private static void sinkFailureTripsThenLifecycleResetRearms() {
        RecordingSink sink = new RecordingSink();
        sink.throwOnRun = true;
        TextBatchSession s = new TextBatchSession(sink, () -> true, m -> { });
        s.submit(quad(0));
        s.flushAfterGui(); // run throws -> immediate retry, gate trips
        check(sink.events.equals(List.of("one 0")), "failed run retried immediate");
        check(s.snapshot().gateTripped(), "gate tripped after sink failure");
        s.submit(quad(1));
        check(sink.events.equals(List.of("one 0", "one 1")), "tripped = immediate");
        sink.throwOnRun = false;
        s.lifecycleReset("logout");
        check(!s.snapshot().gateTripped(), "lifecycle reset re-arms gate");
        s.submit(quad(2));
        s.endFrame();
        check(sink.events.get(2).equals("run 1"), "batching works after reset");
        check(s.snapshot().lifecycleResets() == 1, "reset counted");
    }

    private static void stalePendingFlushedAtReset() {
        RecordingSink sink = new RecordingSink();
        TextBatchSession s = new TextBatchSession(sink, () -> true, m -> { });
        s.submit(quad(0));
        s.submit(quad(1));
        s.lifecycleReset("clone");
        check(sink.events.equals(List.of("run 2")), "pending flushed at reset, not dropped");
        check(s.snapshot().stalePendingAtReset() == 2, "stale pending counted");
        check(s.pendingQuads() == 0, "nothing pending after reset");
    }

    private static void nullSubmitCountedNotThrown() {
        RecordingSink sink = new RecordingSink();
        TextBatchSession s = new TextBatchSession(sink, () -> true, m -> { });
        s.submit(null);
        check(s.snapshot().hookFailures() == 1, "null quad counted as hook failure");
        check(sink.events.isEmpty(), "null quad draws nothing");
    }

    public static void main(String[] args) {
        gateSyncAndFlushPoints();
        settingsFailureFailsOpen();
        sinkFailureTripsThenLifecycleResetRearms();
        stalePendingFlushedAtReset();
        nullSubmitCountedNotThrown();
        System.out.println("TextBatchSessionTests: " + checks + " checks, "
                + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
