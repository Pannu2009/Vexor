package com.arzh.vexor.world;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Bounded memoisation in front of a <em>host</em> sampler — the only
 * value-identical optimisation this package can offer worldgen.
 *
 * <p>Why this exists instead of reusing {@link NoiseMemo} for wiring:
 * {@code NoiseMemo}'s key is only (x, y, z). That is complete for a
 * single self-contained field, but a host adapter may front several
 * samplers (different seeds, density functions, dimensions) or one
 * sampler whose state changes across world loads. A key that omits
 * sampler identity and lifecycle epoch would serve one sampler's value
 * for another's query. This memo's key is therefore
 * (context key, epoch, raw bits of x, y, z), compared exactly before
 * any hit is served; {@code -0.0} and {@code 0.0} are distinct keys,
 * and NaN coordinates bypass the table entirely (NaN keys can never
 * compare equal, and caching them would only evict useful entries).
 *
 * <p>Contract: a hit returns the exact double the host produced for
 * that key earlier in the same epoch. Values are therefore identical
 * to calling the host directly <em>provided</em> the host is pure
 * within the epoch — see {@link HostPurity}; {@link NoiseWiring}
 * refuses to route here without that attestation. This class alone
 * cannot verify purity.
 *
 * <p>Threading: slots are an {@link AtomicReferenceArray} of immutable
 * entries, so publication is volatile (the plain array in
 * {@link NoiseMemo} does not provide that, despite its javadoc).
 * Races may duplicate a host call or lose an entry; the exact key
 * re-comparison on every read means they can never serve a value for
 * the wrong key.
 *
 * <p>Failure split: if the <em>host</em> throws, the failure is wrapped
 * in {@link HostSampleFailure} so the wiring layer can tell "the host
 * failed" (propagate, exactly as unoptimised host code would) apart
 * from "the memo layer failed" (fail open to a direct host call).
 * Without that split, fail-open would call a throwing host twice.
 */
public final class HostFieldMemo {

    /** Default slots: same order of magnitude as {@link NoiseMemo} —
     *  a chunk-generation pass re-asks on the order of thousands of
     *  points; each slot holds one small entry, so worst-case memory
     *  is bounded and known up front. Tune only from measured
     *  hit/replacement counters, not by guessing. */
    public static final int DEFAULT_SLOTS = 8192;

    /** Hard cap: beyond 2^20 slots the table itself is the problem. */
    public static final int MAX_SLOTS = 1 << 20;

    /** Wraps a failure thrown by the host sampler itself. */
    public static final class HostSampleFailure extends RuntimeException {
        HostSampleFailure(RuntimeException cause) {
            super("host sampler failed", cause);
        }
    }

    private record Entry(long contextKey, long epoch,
                         long xBits, long yBits, long zBits, double value) {
    }

    private final SampleSource host;
    private final NoiseWiringCounters counters;
    private final AtomicReferenceArray<Entry> slots;
    private final int slotMask;

    /** Test seam: run before each lookup so tests can inject a
     *  memo-layer failure and prove fail-open. No-op in production. */
    volatile Runnable preLookupHook = () -> { };

    public HostFieldMemo(SampleSource host, int requestedSlots,
                         NoiseWiringCounters counters) {
        this.host = Objects.requireNonNull(host, "host");
        this.counters = Objects.requireNonNull(counters, "counters");
        if (requestedSlots < 1 || requestedSlots > MAX_SLOTS) {
            throw new IllegalArgumentException(
                    "slots must be 1.." + MAX_SLOTS + ", got " + requestedSlots);
        }
        int capacity = 1;
        while (capacity < requestedSlots) {
            capacity <<= 1;
        }
        this.slots = new AtomicReferenceArray<>(capacity);
        this.slotMask = capacity - 1;
    }

    public int slotCount() {
        return slots.length();
    }

    /**
     * Returns the host value for (contextKey, epoch, x, y, z), from the
     * table when an exact-key entry is present, otherwise by calling
     * the host once and storing its value.
     *
     * @throws HostSampleFailure if the host sampler itself throws
     */
    public double sample(long contextKey, long epoch, double x, double y, double z) {
        if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) {
            counters.countMemoBypassedNaN();
            return callHost(x, y, z);
        }
        preLookupHook.run();
        long xBits = Double.doubleToRawLongBits(x);
        long yBits = Double.doubleToRawLongBits(y);
        long zBits = Double.doubleToRawLongBits(z);
        int slot = slotIndex(contextKey, epoch, xBits, yBits, zBits);

        Entry found = slots.get(slot);
        if (found != null
                && found.contextKey() == contextKey
                && found.epoch() == epoch
                && found.xBits() == xBits
                && found.yBits() == yBits
                && found.zBits() == zBits) {
            counters.countMemoHit();
            return found.value();
        }
        counters.countMemoMiss();
        double value = callHost(x, y, z);
        if (found != null) {
            counters.countMemoReplacement();
        }
        slots.set(slot, new Entry(contextKey, epoch, xBits, yBits, zBits, value));
        return value;
    }

    /** Drops every memoised value; counters are left untouched. */
    public void clear() {
        for (int i = 0; i < slots.length(); i++) {
            slots.set(i, null);
        }
        counters.countMemoClear();
    }

    private double callHost(double x, double y, double z) {
        try {
            return host.sample(x, y, z);
        } catch (RuntimeException hostFailure) {
            counters.countHostFailure();
            throw new HostSampleFailure(hostFailure);
        }
    }

    private int slotIndex(long contextKey, long epoch,
                          long xBits, long yBits, long zBits) {
        // Fold every key part through a SplitMix64-style finaliser
        // (standard published integer mixing) so neighbouring lattice
        // points and neighbouring context keys scatter across slots
        // instead of clustering on exponent bits.
        long h = mix64(contextKey);
        h = mix64(h ^ epoch);
        h = mix64(h ^ xBits);
        h = mix64(h ^ yBits);
        h = mix64(h ^ zBits);
        return (int) (h >>> 32) & slotMask;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
