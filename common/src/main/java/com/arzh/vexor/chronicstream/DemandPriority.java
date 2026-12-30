package com.arzh.vexor.chronicstream;

/** Demand urgency; higher rank is served first and can displace lower work. */
public enum DemandPriority {
    PREFETCH(0), LOW(1), NORMAL(2), HIGH(3), CRITICAL(4);

    private final int rank;
    DemandPriority(int rank) { this.rank = rank; }
    public int rank() { return rank; }
}
