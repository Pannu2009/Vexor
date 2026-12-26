package com.arzh.vexor.client.render.textbatch;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Enable switch plus fail-open latch for text batching.
 *
 * <p>When disabled by the user, quads draw immediately. When the batched
 * path fails, {@link #trip} latches batching off (until explicit
 * {@link #reset}) and logs exactly once per trip, so a broken sink cannot
 * spam the log or keep failing every frame.
 */
public final class BatchGate {

    private final Consumer<String> log;
    private boolean enabled = true;
    private boolean tripped;
    private boolean logged;

    public BatchGate(Consumer<String> log) {
        this.log = Objects.requireNonNull(log, "log");
    }

    public boolean batchingAllowed() {
        return enabled && !tripped;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isTripped() {
        return tripped;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Latches batching off after a failure; logs once until reset. */
    public void trip(String detail) {
        tripped = true;
        if (!logged) {
            logged = true;
            log.accept("VEXOR text batching disabled after failure, "
                    + "falling back to immediate drawing: " + detail);
        }
    }

    /** Re-arms batching after a trip (e.g. dimension change, settings apply). */
    public void reset() {
        tripped = false;
        logged = false;
    }
}
