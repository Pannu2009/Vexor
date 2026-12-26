package com.arzh.vexor.client.render.draw;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Fail-open latch for VEXOR drawing. The first GL failure trips the gate:
 * the reason is logged exactly once, and every later frame falls back to
 * vanilla rendering without touching GL again. The gate stays tripped until
 * an explicit {@link #reset()} — renderer restart or dimension change —
 * because a driver that failed once mid-frame will usually fail again, and
 * retrying every frame would spam both the log and the driver.
 *
 * <p>Render-thread only; deliberately unsynchronised, like the rest of draw.
 */
public final class GlFailureGate {

    private final Consumer<String> logOnce;
    private boolean tripped;
    private String tripReason;

    /** @param logOnce sink for the single failure message (e.g. a logger). */
    public GlFailureGate(Consumer<String> logOnce) {
        this.logOnce = Objects.requireNonNull(logOnce, "logOnce");
    }

    public boolean isTripped() {
        return tripped;
    }

    /** Reason for the first trip, or null while the gate is healthy. */
    public String tripReason() {
        return tripReason;
    }

    /**
     * Trips the gate. Only the first trip logs; later trips are silent
     * no-ops so a cascading failure cannot flood the log.
     *
     * @return true if this call was the first trip
     */
    public boolean trip(String reason) {
        if (tripped) {
            return false;
        }
        tripped = true;
        tripReason = Objects.requireNonNull(reason, "reason");
        logOnce.accept("VEXOR drawing disabled, falling back to vanilla: " + reason);
        return true;
    }

    /** Re-arms the gate. Call on renderer restart / dimension change only. */
    public void reset() {
        tripped = false;
        tripReason = null;
    }
}
