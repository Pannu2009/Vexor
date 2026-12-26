package com.arzh.vexor.world;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Diagnostics for the world-noise wiring layer. Measurement only: nothing
 * in the sampling path branches on these values. The counters exist so the
 * benefit (or lack of it) of memoisation is measured under real query
 * patterns instead of claimed, and so every bypass/fail-open is visible.
 */
public final class NoiseWiringCounters {

    private final AtomicLong queries = new AtomicLong();
    private final AtomicLong hostDirectSamples = new AtomicLong();
    private final AtomicLong hostFailures = new AtomicLong();
    private final AtomicLong memoHits = new AtomicLong();
    private final AtomicLong memoMisses = new AtomicLong();
    private final AtomicLong memoReplacements = new AtomicLong();
    private final AtomicLong memoRefusedUnverified = new AtomicLong();
    private final AtomicLong memoBypassedNaN = new AtomicLong();
    private final AtomicLong memoFailures = new AtomicLong();
    private final AtomicLong memoTrips = new AtomicLong();
    private final AtomicLong failOpens = new AtomicLong();
    private final AtomicLong experimentalSamples = new AtomicLong();
    private final AtomicLong experimentalFailures = new AtomicLong();
    private final AtomicLong epochAdvances = new AtomicLong();
    private final AtomicLong memoClears = new AtomicLong();

    void countQuery() { queries.incrementAndGet(); }
    void countHostDirect() { hostDirectSamples.incrementAndGet(); }
    void countHostFailure() { hostFailures.incrementAndGet(); }
    void countMemoHit() { memoHits.incrementAndGet(); }
    void countMemoMiss() { memoMisses.incrementAndGet(); }
    void countMemoReplacement() { memoReplacements.incrementAndGet(); }
    void countMemoRefusedUnverified() { memoRefusedUnverified.incrementAndGet(); }
    void countMemoBypassedNaN() { memoBypassedNaN.incrementAndGet(); }
    void countMemoFailure() { memoFailures.incrementAndGet(); }
    void countMemoTrip() { memoTrips.incrementAndGet(); }
    void countFailOpen() { failOpens.incrementAndGet(); }
    void countExperimentalSample() { experimentalSamples.incrementAndGet(); }
    void countExperimentalFailure() { experimentalFailures.incrementAndGet(); }
    void countEpochAdvance() { epochAdvances.incrementAndGet(); }
    void countMemoClear() { memoClears.incrementAndGet(); }

    /** Point-in-time copy. Fields are read individually, so a snapshot
     *  taken while other threads sample is approximate, never torn. */
    public record Snapshot(long queries, long hostDirectSamples, long hostFailures,
                           long memoHits, long memoMisses, long memoReplacements,
                           long memoRefusedUnverified, long memoBypassedNaN,
                           long memoFailures, long memoTrips, long failOpens,
                           long experimentalSamples, long experimentalFailures,
                           long epochAdvances, long memoClears) {

        /** Hit fraction of memo lookups, 0 when no lookups yet. */
        public double memoHitRate() {
            long lookups = memoHits + memoMisses;
            return lookups == 0 ? 0.0 : (double) memoHits / (double) lookups;
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(queries.get(), hostDirectSamples.get(), hostFailures.get(),
                memoHits.get(), memoMisses.get(), memoReplacements.get(),
                memoRefusedUnverified.get(), memoBypassedNaN.get(),
                memoFailures.get(), memoTrips.get(), failOpens.get(),
                experimentalSamples.get(), experimentalFailures.get(),
                epochAdvances.get(), memoClears.get());
    }

    /** Zeroes every counter. Not atomic across fields; intended for a
     *  quiesced adapter or a fresh measurement window. */
    public void reset() {
        queries.set(0);
        hostDirectSamples.set(0);
        hostFailures.set(0);
        memoHits.set(0);
        memoMisses.set(0);
        memoReplacements.set(0);
        memoRefusedUnverified.set(0);
        memoBypassedNaN.set(0);
        memoFailures.set(0);
        memoTrips.set(0);
        failOpens.set(0);
        experimentalSamples.set(0);
        experimentalFailures.set(0);
        epochAdvances.set(0);
        memoClears.set(0);
    }
}
