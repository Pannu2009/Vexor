package com.arzh.vexor.logic;

/** Per-feature on/off gate. Off means the unoptimised path runs: fail-open. */
public final class LogicGate {
    private boolean enabled;
    private final LogicCounters counters = new LogicCounters();

    public LogicGate(boolean initiallyEnabled) { this.enabled = initiallyEnabled; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean value) { this.enabled = value; }
    public LogicCounters counters() { return counters; }
}
