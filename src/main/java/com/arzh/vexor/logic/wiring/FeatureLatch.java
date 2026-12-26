package com.arzh.vexor.logic.wiring;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Per-feature fail-open latch for logic wiring.
 *
 * <p>One failure trips the latch for the rest of the server session:
 * a logic bug that fired once will usually fire every tick, and the
 * safe state is always the unoptimised answer (tick everything, run
 * every task, brute-force the query). The trip is logged exactly
 * once through the supplied sink. {@link #reset()} is called on
 * server stop so a fresh world starts un-tripped; user enable/disable
 * lives in {@link LogicWiringConfig}, not here.
 *
 * <p>Server-thread only, like the cores it guards.
 */
public final class FeatureLatch {

    private final String featureName;
    private final Consumer<String> logSink;
    private boolean tripped;
    private long failures;
    private long suppressedCalls;

    public FeatureLatch(String featureName, Consumer<String> logSink) {
        this.featureName = Objects.requireNonNull(featureName, "featureName");
        this.logSink = logSink != null ? logSink : message -> { };
    }

    public String featureName() {
        return featureName;
    }

    /** True while the optimised path may run. */
    public boolean active() {
        if (tripped) {
            suppressedCalls++;
            return false;
        }
        return true;
    }

    /** Peek without counting a suppressed call (for diagnostics). */
    public boolean tripped() {
        return tripped;
    }

    /** Record a failure; trips and logs once. Never throws. */
    public void recordFailure(Throwable cause) {
        failures++;
        if (!tripped) {
            tripped = true;
            try {
                logSink.accept("VEXOR logic feature disabled for this "
                        + "session (fail-open to vanilla): " + featureName
                        + " (" + cause + ")");
            } catch (Throwable ignored) {
                // Logging must never mask the fail-open path.
            }
        }
    }

    public void reset() {
        tripped = false;
        failures = 0;
        suppressedCalls = 0;
    }

    public long failures() {
        return failures;
    }

    public long suppressedCalls() {
        return suppressedCalls;
    }
}
