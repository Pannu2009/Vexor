package com.arzh.vexor.tick;

import java.util.concurrent.atomic.AtomicLong;

/** Diagnostics counters for the skip coordinator. Thread-safe, lock-free. */
public final class SkipCounters {

    private final AtomicLong decided = new AtomicLong();
    private final AtomicLong ranBoth = new AtomicLong();
    private final AtomicLong skippedTick = new AtomicLong();
    private final AtomicLong skippedRender = new AtomicLong();
    private final AtomicLong exemptRuns = new AtomicLong();
    private final AtomicLong budgetSkips = new AtomicLong();
    private final AtomicLong failOpens = new AtomicLong();

    void record(SkipDecision decision, boolean exempt, boolean budgetSkip) {
        decided.incrementAndGet();
        if (decision.shouldTick() && decision.shouldRender()) {
            ranBoth.incrementAndGet();
        }
        if (!decision.shouldTick()) {
            skippedTick.incrementAndGet();
        }
        if (!decision.shouldRender()) {
            skippedRender.incrementAndGet();
        }
        if (exempt) {
            exemptRuns.incrementAndGet();
        }
        if (budgetSkip) {
            budgetSkips.incrementAndGet();
        }
    }

    void recordFailOpen() {
        decided.incrementAndGet();
        ranBoth.incrementAndGet();
        failOpens.incrementAndGet();
    }

    public long decided() {
        return decided.get();
    }

    public long ranBoth() {
        return ranBoth.get();
    }

    public long skippedTick() {
        return skippedTick.get();
    }

    public long skippedRender() {
        return skippedRender.get();
    }

    public long exemptRuns() {
        return exemptRuns.get();
    }

    public long budgetSkips() {
        return budgetSkips.get();
    }

    public long failOpens() {
        return failOpens.get();
    }
}
