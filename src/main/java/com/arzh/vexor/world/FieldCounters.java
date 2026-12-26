package com.arzh.vexor.world;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Diagnostics counters for the noise optimisation layer. Measurement only:
 * nothing in the sampling path branches on these values.
 */
public final class FieldCounters {

    private final AtomicLong queries = new AtomicLong();
    private final AtomicLong memoHits = new AtomicLong();
    private final AtomicLong memoMisses = new AtomicLong();
    private final AtomicLong memoReplacements = new AtomicLong();
    private final AtomicLong failures = new AtomicLong();
    private final AtomicLong fallbacks = new AtomicLong();
    private final AtomicLong batchCalls = new AtomicLong();
    private final AtomicLong batchSamples = new AtomicLong();

    void countQuery() { queries.incrementAndGet(); }
    void countHit() { memoHits.incrementAndGet(); }
    void countMiss() { memoMisses.incrementAndGet(); }
    void countReplacement() { memoReplacements.incrementAndGet(); }
    void countFailure() { failures.incrementAndGet(); }
    void countFallback() { fallbacks.incrementAndGet(); }
    void countBatch(int samples) {
        batchCalls.incrementAndGet();
        batchSamples.addAndGet(samples);
    }

    public long queries() { return queries.get(); }
    public long memoHits() { return memoHits.get(); }
    public long memoMisses() { return memoMisses.get(); }
    public long memoReplacements() { return memoReplacements.get(); }
    public long failures() { return failures.get(); }
    public long fallbacks() { return fallbacks.get(); }
    public long batchCalls() { return batchCalls.get(); }
    public long batchSamples() { return batchSamples.get(); }

    /** Hit fraction of memo lookups, 0 when no lookups yet. */
    public double hitRate() {
        long lookups = memoHits.get() + memoMisses.get();
        return lookups == 0 ? 0.0 : (double) memoHits.get() / (double) lookups;
    }

    public void reset() {
        queries.set(0);
        memoHits.set(0);
        memoMisses.set(0);
        memoReplacements.set(0);
        failures.set(0);
        fallbacks.set(0);
        batchCalls.set(0);
        batchSamples.set(0);
    }
}
