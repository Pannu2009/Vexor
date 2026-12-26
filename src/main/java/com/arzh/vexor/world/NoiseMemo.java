package com.arzh.vexor.world;

import java.util.Objects;

/**
 * Bounded memoisation of identical coordinate queries against one source.
 *
 * <p>Design: direct-mapped slot table, power-of-two capacity, exact key
 * comparison on raw double bits before any hit is served, replace on
 * collision. No allocation after construction, no eviction list to
 * maintain, O(1) lookup. A hit returns the stored double, which is the
 * exact value direct evaluation produced — output is bit-identical with
 * or without the memo.
 *
 * <p>Threading: entries are immutable and published via volatile slot
 * writes. Concurrent races may duplicate a computation or lose an entry;
 * they can never serve a value for the wrong key, because the key is
 * re-compared exactly on every read.
 */
public final class NoiseMemo implements SampleSource {

    /**
     * Default slots. A chunk-generation pass re-asks on the order of
     * thousands of distinct points (16x16 columns times height/feature
     * probes); 8192 slots covers that working set with headroom. Each slot
     * holds one small entry (~40 bytes), so worst-case memo memory is
     * roughly 320 KB — bounded and known up front.
     */
    public static final int DEFAULT_SLOTS = 8192;

    /** Hard cap: 2^20 slots ≈ 40 MB worst case; beyond that is a bug. */
    public static final int MAX_SLOTS = 1 << 20;

    private record Entry(long xBits, long yBits, long zBits, double value) {
    }

    private final SampleSource source;
    private final FieldCounters counters;
    private final Entry[] slots;
    private final int slotMask;

    public NoiseMemo(SampleSource source, int requestedSlots, FieldCounters counters) {
        this.source = Objects.requireNonNull(source, "source");
        this.counters = Objects.requireNonNull(counters, "counters");
        if (requestedSlots < 1 || requestedSlots > MAX_SLOTS) {
            throw new IllegalArgumentException(
                    "slots must be 1.." + MAX_SLOTS + ", got " + requestedSlots);
        }
        int capacity = 1;
        while (capacity < requestedSlots) {
            capacity <<= 1;
        }
        this.slots = new Entry[capacity];
        this.slotMask = capacity - 1;
    }

    public NoiseMemo(SampleSource source, FieldCounters counters) {
        this(source, DEFAULT_SLOTS, counters);
    }

    public int slotCount() {
        return slots.length;
    }

    @Override
    public double sample(double x, double y, double z) {
        // NaN never caches: NaN keys cannot compare equal, and caching
        // them would only evict useful entries.
        if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) {
            return source.sample(x, y, z);
        }
        long xBits = Double.doubleToRawLongBits(x);
        long yBits = Double.doubleToRawLongBits(y);
        long zBits = Double.doubleToRawLongBits(z);
        int slot = slotIndex(xBits, yBits, zBits);

        Entry found = slots[slot];
        if (found != null
                && found.xBits() == xBits
                && found.yBits() == yBits
                && found.zBits() == zBits) {
            counters.countHit();
            return found.value();
        }
        counters.countMiss();
        double value = source.sample(x, y, z);
        if (found != null) {
            counters.countReplacement();
        }
        slots[slot] = new Entry(xBits, yBits, zBits, value);
        return value;
    }

    /** Drops every memoised value; counters are left untouched. */
    public void clear() {
        java.util.Arrays.fill(slots, null);
    }

    private int slotIndex(long xBits, long yBits, long zBits) {
        // Fold the three keys through the same integer finaliser family as
        // seed mixing so neighbouring lattice points scatter across slots
        // instead of clustering (coordinates differing by 1.0 differ only
        // in exponent bits, which a naive XOR would keep clustered).
        long h = GradientField.mix64(xBits);
        h = GradientField.mix64(h ^ yBits);
        h = GradientField.mix64(h ^ zBits);
        return (int) (h >>> 32) & slotMask;
    }
}
