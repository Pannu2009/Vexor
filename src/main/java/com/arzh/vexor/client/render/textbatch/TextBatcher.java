package com.arzh.vexor.client.render.textbatch;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Accumulates consecutive glyph quads sharing atlas + render state and
 * submits them as one run, preserving exact submission (painter) order.
 *
 * <p>Single active run by design: grouping only consecutive quads means
 * overlapping translucent text can never be reordered. Flush triggers:
 * atlas change, state change, capacity, explicit {@link #flush}, and
 * {@link #endFrame}. Any sink failure trips the gate and the affected
 * quads retry through immediate drawing; nothing throws into the frame.
 *
 * <p>Not thread-safe: text rendering is render-thread work.
 */
public final class TextBatcher {

    /**
     * Quads per run. Derived: one staged glyph quad is 4 vertices x
     * (3 position + 2 UV + 1 packed colour + 1 light) floats = 112 bytes;
     * 2048 quads stage ~224 KiB, and a full HUD/sign frame is typically
     * far below 2048 glyphs, so capacity flushes stay rare.
     */
    public static final int RUN_CAPACITY = 2048;

    private final GlyphSink sink;
    private final BatchGate gate;
    private final BatchCounters counters = new BatchCounters();
    private final int capacity;
    private final List<GlyphQuad> run = new ArrayList<>();
    private int runAtlasId;
    private int runStateKey;

    public TextBatcher(GlyphSink sink, BatchGate gate) {
        this(sink, gate, RUN_CAPACITY);
    }

    /** Capacity is injectable for tests; production uses {@link #RUN_CAPACITY}. */
    public TextBatcher(GlyphSink sink, BatchGate gate, int capacity) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.gate = Objects.requireNonNull(gate, "gate");
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
    }

    public BatchCounters counters() {
        return counters;
    }

    public BatchGate gate() {
        return gate;
    }

    public int pendingQuads() {
        return run.size();
    }

    /** Submits one glyph quad. Never throws. */
    public void submit(GlyphQuad quad) {
        Objects.requireNonNull(quad, "quad");
        counters.countSubmitted();
        if (!gate.batchingAllowed()) {
            drawImmediate(quad);
            return;
        }
        if (!run.isEmpty() && quad.atlasId() != runAtlasId) {
            flushRun(FlushReason.ATLAS_CHANGE);
        } else if (!run.isEmpty() && quad.stateKey() != runStateKey) {
            flushRun(FlushReason.STATE_CHANGE);
        }
        if (!gate.batchingAllowed()) {
            // The flush above failed and tripped the gate.
            drawImmediate(quad);
            return;
        }
        if (run.isEmpty()) {
            runAtlasId = quad.atlasId();
            runStateKey = quad.stateKey();
        }
        run.add(quad);
        if (run.size() >= capacity) {
            flushRun(FlushReason.CAPACITY);
        }
    }

    /** Flushes any pending run now. No-op when empty. Never throws. */
    public void flush() {
        flushRun(FlushReason.EXPLICIT);
    }

    /** Frame-end flush; same mechanics, distinct diagnostics reason. */
    public void endFrame() {
        flushRun(FlushReason.FRAME_END);
    }

    private void flushRun(FlushReason reason) {
        if (run.isEmpty()) {
            return;
        }
        List<GlyphQuad> toDraw = new ArrayList<>(run);
        int atlasId = runAtlasId;
        int stateKey = runStateKey;
        run.clear();
        try {
            sink.drawRun(atlasId, stateKey, toDraw);
            counters.countBatchedRun(toDraw.size(), reason);
        } catch (RuntimeException failure) {
            counters.countGateTrip();
            gate.trip(String.valueOf(failure));
            for (GlyphQuad quad : toDraw) {
                drawImmediate(quad);
            }
        }
    }

    private void drawImmediate(GlyphQuad quad) {
        try {
            sink.drawOne(quad);
            counters.countImmediate();
        } catch (RuntimeException failure) {
            // Last resort: drop rather than crash the frame.
            counters.countDropped();
            if (!gate.isTripped()) {
                counters.countGateTrip();
                gate.trip(String.valueOf(failure));
            }
        }
    }
}
