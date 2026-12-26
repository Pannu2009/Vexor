package com.arzh.vexor.world;

/**
 * The one switch for the noise optimisation layer. When off, every query
 * goes straight to direct evaluation. Starts on; a failure in the
 * optimised path can trip it off (see {@link GuardedField}) so a broken
 * optimisation costs one failure, not one per query. Re-enabling is an
 * explicit caller decision.
 */
public final class FieldGate {

    private volatile boolean enabled = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Trips the gate off. Idempotent. */
    public void trip() {
        enabled = false;
    }
}
