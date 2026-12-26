package com.arzh.vexor.culling;

import java.util.concurrent.atomic.AtomicBoolean;

/** Feature gate. Off means every decision fails open to drawing/ticking. */
public final class CullGate {

    private final AtomicBoolean enabled;

    public CullGate(boolean initiallyEnabled) {
        this.enabled = new AtomicBoolean(initiallyEnabled);
    }

    public boolean enabled() {
        return enabled.get();
    }

    public void setEnabled(boolean value) {
        enabled.set(value);
    }
}
