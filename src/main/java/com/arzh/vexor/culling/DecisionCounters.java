package com.arzh.vexor.culling;

import java.util.concurrent.atomic.AtomicLong;

/** Diagnostics counters for culling/extras decisions. */
public final class DecisionCounters {
    public final AtomicLong drawn = new AtomicLong();
    public final AtomicLong skippedDistance = new AtomicLong();
    public final AtomicLong skippedOccluded = new AtomicLong();
    public final AtomicLong exempt = new AtomicLong();
    public final AtomicLong probeBudgetExhausted = new AtomicLong();
    public final AtomicLong failures = new AtomicLong();
    public final AtomicLong cacheHits = new AtomicLong();
    public String summary() {
        return "drawn=" + drawn.get() + " distSkip=" + skippedDistance.get()
            + " occlSkip=" + skippedOccluded.get() + " exempt=" + exempt.get()
            + " budgetOut=" + probeBudgetExhausted.get()
            + " failures=" + failures.get() + " cacheHits=" + cacheHits.get();
    }
}
