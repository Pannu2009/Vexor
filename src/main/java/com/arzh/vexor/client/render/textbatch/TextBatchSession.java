package com.arzh.vexor.client.render.textbatch;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Wiring-facing owner of one {@link TextBatcher}: syncs the user gate,
 * counts hook activity, and guarantees no hook call throws into a frame.
 *
 * <p>Pure Java (no Minecraft/NeoForge imports) so the wiring logic is
 * unit-testable; the platform hooks class only forwards render events
 * into the methods here.
 *
 * <p>Fail-open contract: this session never intercepts or cancels vanilla
 * text. It only batches glyph quads that VEXOR call sites submit through
 * {@link #submit}. Gate off, gate tripped, or a settings-read failure all
 * degrade submitted quads to immediate drawing through the sink (the same
 * vertices, unbatched); vanilla HUD/sign text is untouched either way.
 *
 * <p>Render-thread only, same contract as {@link TextBatcher}.
 */
public final class TextBatchSession {

    /** Wiring counters plus the batcher's own snapshot and gate state. */
    public record SessionSnapshot(
            BatchCounters.BatchSnapshot batch,
            boolean gateEnabled,
            boolean gateTripped,
            int pendingQuads,
            long guiFlushes,
            long levelFlushes,
            long frameEnds,
            long lifecycleResets,
            long stalePendingAtReset,
            long settingsReadFailures,
            long hookFailures) {
    }

    private final TextBatcher batcher;
    private final BooleanSupplier userEnabled;
    private final Consumer<String> log;

    private long guiFlushes;
    private long levelFlushes;
    private long frameEnds;
    private long lifecycleResets;
    private long stalePendingAtReset;
    private long settingsReadFailures;
    private long hookFailures;
    private boolean settingsFailureLogged;

    public TextBatchSession(GlyphSink sink, BooleanSupplier userEnabled,
                            Consumer<String> log) {
        Objects.requireNonNull(sink, "sink");
        this.userEnabled = Objects.requireNonNull(userEnabled, "userEnabled");
        this.log = Objects.requireNonNull(log, "log");
        this.batcher = new TextBatcher(sink, new BatchGate(log));
        syncGate();
    }

    /** Submits one VEXOR-owned glyph quad. Never throws. */
    public void submit(GlyphQuad quad) {
        if (quad == null) {
            hookFailures++;
            return;
        }
        syncGate();
        guard("submit", () -> batcher.submit(quad));
    }

    /** Flush point after the GUI/HUD pass. Never throws. */
    public void flushAfterGui() {
        guiFlushes++;
        syncGate();
        guard("flushAfterGui", batcher::flush);
    }

    /** Flush point after block entities (signs) in the level pass. */
    public void flushAfterLevel() {
        levelFlushes++;
        syncGate();
        guard("flushAfterLevel", batcher::flush);
    }

    /** Frame-end safety net: nothing may stay pending across frames. */
    public void endFrame() {
        frameEnds++;
        syncGate();
        guard("endFrame", batcher::endFrame);
    }

    /**
     * Logout / player-clone (dimension change) reset: flush anything still
     * pending in submission order, then re-arm a tripped gate so one bad
     * world/session does not disable batching forever. Never throws.
     */
    public void lifecycleReset(String reason) {
        lifecycleResets++;
        if (batcher.pendingQuads() > 0) {
            stalePendingAtReset += batcher.pendingQuads();
            guard("lifecycleReset.flush", batcher::flush);
        }
        guard("lifecycleReset.gate", () -> batcher.gate().reset());
        syncGate();
        log.accept("VEXOR text batching reset (" + reason + ")");
    }

    public int pendingQuads() {
        return batcher.pendingQuads();
    }

    public SessionSnapshot snapshot() {
        return new SessionSnapshot(
                batcher.counters().snapshot(),
                batcher.gate().isEnabled(),
                batcher.gate().isTripped(),
                batcher.pendingQuads(),
                guiFlushes, levelFlushes, frameEnds,
                lifecycleResets, stalePendingAtReset,
                settingsReadFailures, hookFailures);
    }

    /**
     * Reads the user toggle into the gate. A throwing settings supplier
     * fails open: batching off (immediate drawing), counted, logged once.
     */
    private void syncGate() {
        try {
            batcher.gate().setEnabled(userEnabled.getAsBoolean());
        } catch (Throwable failure) {
            settingsReadFailures++;
            batcher.gate().setEnabled(false);
            if (!settingsFailureLogged) {
                settingsFailureLogged = true;
                log.accept("VEXOR text batching settings read failed, "
                        + "drawing immediate: " + failure);
            }
        }
    }

    private void guard(String stage, Runnable work) {
        try {
            work.run();
        } catch (Throwable failure) {
            // TextBatcher already fail-opens sink errors; this is the last
            // line so a wiring bug can never crash a render event handler.
            hookFailures++;
            batcher.gate().trip(stage + ": " + failure);
        }
    }
}
