package com.arzh.vexor.culling;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Gate with failure latch: a feature runs only while enabled and not
 * tripped. Repeated failures trip the latch (fail-open: caller falls back
 * to vanilla behaviour) and log exactly once via the supplied sink.
 */
public final class FeatureSwitch {
    private final AtomicBoolean enabled;
    private final AtomicBoolean tripped = new AtomicBoolean(false);
    private final AtomicInteger failures = new AtomicInteger();
    private final int failureLimit;
    private final Consumer<String> logSink;
    private final String featureName;

    public FeatureSwitch(String featureName, boolean initiallyEnabled,
                         int failureLimit, Consumer<String> logSink) {
        this.featureName = featureName;
        this.enabled = new AtomicBoolean(initiallyEnabled);
        this.failureLimit = Math.max(1, failureLimit);
        this.logSink = logSink != null ? logSink : s -> { };
    }
    public boolean active() { return enabled.get() && !tripped.get(); }
    public boolean tripped() { return tripped.get(); }
    public void setEnabled(boolean on) { enabled.set(on); }
    /** Record a failure; trips (and logs once) at the configured limit. */
    public void recordFailure(Throwable cause) {
        if (failures.incrementAndGet() >= failureLimit
                && tripped.compareAndSet(false, true)) {
            logSink.accept("VEXOR feature disabled after repeated failures: "
                    + featureName + " (" + cause + ")");
        }
    }
    public void reset() { failures.set(0); tripped.set(false); }
}
