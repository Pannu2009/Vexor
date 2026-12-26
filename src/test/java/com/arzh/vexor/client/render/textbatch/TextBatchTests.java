package com.arzh.vexor.client.render.textbatch;

import java.util.ArrayList;
import java.util.List;

/**
 * Plain-Java test harness (no framework). Run:
 * java -cp <classes> com.arzh.vexor.client.render.textbatch.TextBatchTests
 */
public final class TextBatchTests {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    /** Records every sink call in order; can be armed to throw. */
    private static final class RecordingSink implements GlyphSink {
        final List<String> events = new ArrayList<>();
        boolean throwOnRun;
        boolean throwOnOne;

        @Override
        public void drawRun(int atlasId, int stateKey, List<GlyphQuad> quads) {
            if (throwOnRun) {
                throw new IllegalStateException("run boom");
            }
            StringBuilder sb = new StringBuilder("run a=" + atlasId + " s=" + stateKey + " [");
            for (GlyphQuad q : quads) {
                sb.append((int) q.x0()).append(',');
            }
            events.add(sb.append(']').toString());
        }

        @Override
        public void drawOne(GlyphQuad quad) {
            if (throwOnOne) {
                throw new IllegalStateException("one boom");
            }
            events.add("one " + (int) quad.x0());
        }
    }

    private static GlyphQuad quad(int atlas, int state, int id) {
        return GlyphQuad.axisAligned(atlas, state, id, 0, id + 1, 1,
                0, 0, 1, 1, 0xFFFFFFFF, 15);
    }

    private static TextBatcher batcher(RecordingSink sink, List<String> logs, int capacity) {
        return new TextBatcher(sink, new BatchGate(logs::add), capacity);
    }

    private static void groupingAndOrderPreserved() {
        RecordingSink sink = new RecordingSink();
        TextBatcher b = batcher(sink, new ArrayList<>(), 100);
        b.submit(quad(1, 0, 0));
        b.submit(quad(1, 0, 1));
        b.submit(quad(1, 0, 2));
        check(sink.events.isEmpty(), "nothing drawn before flush");
        check(b.pendingQuads() == 3, "3 pending");
        b.endFrame();
        check(sink.events.equals(List.of("run a=1 s=0 [0,1,2,]")),
                "one run, order preserved: " + sink.events);
        var snap = b.counters().snapshot();
        check(snap.submitted() == 3 && snap.batchedQuads() == 3 && snap.flushedRuns() == 1,
                "counters after frame");
        check(snap.flushesByReason().get(FlushReason.FRAME_END) == 1L, "frame-end reason counted");
    }

    private static void atlasAndStateChangesFlush() {
        RecordingSink sink = new RecordingSink();
        TextBatcher b = batcher(sink, new ArrayList<>(), 100);
        b.submit(quad(1, 0, 0));
        b.submit(quad(2, 0, 1)); // atlas change
        b.submit(quad(2, 7, 2)); // state change
        b.submit(quad(1, 0, 3)); // back to first atlas: must NOT merge with run 1
        b.flush();
        check(sink.events.equals(List.of(
                        "run a=1 s=0 [0,]", "run a=2 s=0 [1,]",
                        "run a=2 s=7 [2,]", "run a=1 s=0 [3,]")),
                "consecutive-only grouping, exact order: " + sink.events);
        var snap = b.counters().snapshot();
        check(snap.flushesByReason().get(FlushReason.ATLAS_CHANGE) == 2L, "atlas flushes=2");
        check(snap.flushesByReason().get(FlushReason.STATE_CHANGE) == 1L, "state flushes=1");
        check(snap.flushesByReason().get(FlushReason.EXPLICIT) == 1L, "explicit flushes=1");
    }

    private static void capacityFlush() {
        RecordingSink sink = new RecordingSink();
        TextBatcher b = batcher(sink, new ArrayList<>(), 3);
        for (int i = 0; i < 7; i++) {
            b.submit(quad(1, 0, i));
        }
        b.endFrame();
        check(sink.events.equals(List.of(
                        "run a=1 s=0 [0,1,2,]", "run a=1 s=0 [3,4,5,]", "run a=1 s=0 [6,]")),
                "capacity runs: " + sink.events);
        check(b.counters().snapshot().flushesByReason()
                .get(FlushReason.CAPACITY) == 2L, "capacity flushes=2");
    }

    private static void emptyFlushIsNoop() {
        RecordingSink sink = new RecordingSink();
        TextBatcher b = batcher(sink, new ArrayList<>(), 10);
        b.flush();
        b.endFrame();
        check(sink.events.isEmpty(), "empty flush draws nothing");
        check(b.counters().snapshot().flushedRuns() == 0, "no runs counted");
    }

    private static void gateOffDrawsImmediate() {
        RecordingSink sink = new RecordingSink();
        TextBatcher b = batcher(sink, new ArrayList<>(), 10);
        b.gate().setEnabled(false);
        b.submit(quad(1, 0, 0));
        b.submit(quad(1, 0, 1));
        check(sink.events.equals(List.of("one 0", "one 1")), "gate off = immediate");
        check(b.counters().snapshot().immediateQuads() == 2, "immediate counted");
    }

    private static void runFailureFailsOpen() {
        RecordingSink sink = new RecordingSink();
        sink.throwOnRun = true;
        List<String> logs = new ArrayList<>();
        TextBatcher b = batcher(sink, logs, 10);
        b.submit(quad(1, 0, 0));
        b.submit(quad(1, 0, 1));
        b.endFrame(); // run throws -> both retry immediate, gate trips
        check(sink.events.equals(List.of("one 0", "one 1")),
                "failed run retried immediate in order: " + sink.events);
        check(b.gate().isTripped(), "gate tripped");
        check(logs.size() == 1, "logged exactly once");
        b.submit(quad(1, 0, 2)); // tripped: immediate, no run attempt
        check(sink.events.equals(List.of("one 0", "one 1", "one 2")), "post-trip immediate");
        check(logs.size() == 1, "still one log line");
        var snap = b.counters().snapshot();
        check(snap.gateTrips() == 1 && snap.immediateQuads() == 3 && snap.batchedQuads() == 0,
                "fail-open counters");
        // Reset re-arms.
        sink.throwOnRun = false;
        b.gate().reset();
        b.submit(quad(1, 0, 3));
        b.endFrame();
        check(sink.events.get(3).equals("run a=1 s=0 [3,]"), "reset re-arms batching");
    }

    private static void failureDuringKeyChangeFlush() {
        RecordingSink sink = new RecordingSink();
        sink.throwOnRun = true;
        TextBatcher b = batcher(sink, new ArrayList<>(), 10);
        b.submit(quad(1, 0, 0));
        b.submit(quad(2, 0, 1)); // atlas-change flush throws; quad 1 immediate too
        check(sink.events.equals(List.of("one 0", "one 1")),
                "key-change failure fails open for both: " + sink.events);
        check(b.pendingQuads() == 0, "nothing left pending");
    }

    private static void immediateFailureDropsAndCounts() {
        RecordingSink sink = new RecordingSink();
        sink.throwOnOne = true;
        List<String> logs = new ArrayList<>();
        TextBatcher b = batcher(sink, logs, 10);
        b.gate().setEnabled(false);
        b.submit(quad(1, 0, 0));
        b.submit(quad(1, 0, 1));
        var snap = b.counters().snapshot();
        check(snap.droppedQuads() == 2, "both dropped, no throw into frame");
        check(logs.size() == 1, "drop failure logged once");
    }

    private static void validation() {
        boolean threw = false;
        try {
            GlyphQuad.axisAligned(1, 0, 0, 0, 1, 1, 0, 0, 1, 1, 0, 16);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "lightLevel 16 rejected");
        threw = false;
        try {
            GlyphQuad.axisAligned(1, 0, Float.NaN, 0, 1, 1, 0, 0, 1, 1, 0, 15);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "NaN coordinate rejected");
        threw = false;
        try {
            new TextBatcher(new RecordingSink(), new BatchGate(s -> { }), 0);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "capacity 0 rejected");
    }

    public static void main(String[] args) {
        groupingAndOrderPreserved();
        atlasAndStateChangesFlush();
        capacityFlush();
        emptyFlushIsNoop();
        gateOffDrawsImmediate();
        runFailureFailsOpen();
        failureDuringKeyChangeFlush();
        immediateFailureDropsAndCounts();
        validation();
        System.out.println("TextBatchTests: " + checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
