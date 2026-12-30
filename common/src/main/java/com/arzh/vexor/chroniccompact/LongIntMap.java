package com.arzh.vexor.chroniccompact;

import java.util.Arrays;

/**
 * Open-addressing long-&gt;int map (linear probing, power-of-two table, load
 * factor 0.7). The intended key is a packed position/section long
 * ({@link PackedPos}) mapping to a dense row/state id, replacing
 * {@code HashMap<Long,Integer>}: no boxed key, no boxed value, no per-entry
 * node object. Retained table bytes are 13 per slot (8 key + 4 value + 1
 * state) versus roughly 80+ bytes per entry for a boxed map entry at the
 * same load factor.
 *
 * <p>Missing keys return the caller-supplied default, so every int value
 * (including -1) stays storable. Deletion uses tombstones; the table
 * rehashes when tombstones dominate and shrinks on {@link #trimToSize()}.
 *
 * <p>Bounded variant: {@link #LongIntMap(int, int)} caps the entry count.
 * Inserting a <em>new</em> key past the cap throws
 * {@link IllegalStateException}; overwriting an existing key always works.
 * The default constructor is unbounded (caller owns growth) but table size
 * is still capped at 2^30 slots instead of overflowing.
 *
 * <p>Not thread-safe; confine to one thread or guard externally.
 * {@link #equals}/{@link #hashCode} are content-based and order-independent
 * (Map-style: sum of {@code (int)(key ^ (key >>> 32)) ^ value}).
 */
public final class LongIntMap {
    private static final byte EMPTY = 0, USED = 1, TOMB = 2;
    private static final int MAX_CAPACITY = 1 << 30;

    private long[] keys;
    private int[] values;
    private byte[] state;
    private int size, tombs, mask;
    private final int maxEntries; // <= 0 means unbounded

    public LongIntMap() { this(64, 0); }

    public LongIntMap(int expected) { this(expected, 0); }

    /**
     * @param expected   entries expected soon (sizes the first table)
     * @param maxEntries hard cap on live entries; {@code <= 0} = unbounded
     */
    public LongIntMap(int expected, int maxEntries) {
        int cap = capacityFor(expected);
        keys = new long[cap];
        values = new int[cap];
        state = new byte[cap];
        mask = cap - 1;
        this.maxEntries = maxEntries;
    }

    static int capacityFor(int expected) {
        if (expected < 0) throw new IllegalArgumentException("expected " + expected);
        int cap = 16;
        while (cap < expected / 0.7 + 1) {
            if (cap >= MAX_CAPACITY)
                throw new IllegalArgumentException("expected too large: " + expected);
            cap <<= 1;
        }
        return cap;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public int capacity() { return keys.length; }
    public int maxEntries() { return maxEntries; }

    /** Rough retained bytes of the table arrays (excludes object headers). */
    public long retainedBytes() {
        return 8L * keys.length + 4L * values.length + state.length;
    }

    private static int hash(long k) {
        k ^= k >>> 33;
        k *= 0xff51afd7ed558ccdL;
        k ^= k >>> 33;
        k *= 0xc4ceb9fe1a85ec53L;
        k ^= k >>> 33;
        return (int) k;
    }

    public int get(long key, int def) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) return def;
            if (s == USED && keys[i] == key) return values[i];
            i = (i + 1) & mask;
        }
    }

    public boolean containsKey(long key) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) return false;
            if (s == USED && keys[i] == key) return true;
            i = (i + 1) & mask;
        }
    }

    /** @return previous value, or {@code def} if absent. */
    public int put(long key, int value, int def) {
        int i = hash(key) & mask, firstTomb = -1;
        while (true) {
            byte s = state[i];
            if (s == USED && keys[i] == key) {
                int old = values[i];
                values[i] = value;
                return old;
            }
            if (s == TOMB && firstTomb < 0) firstTomb = i;
            if (s == EMPTY) break;
            i = (i + 1) & mask;
        }
        // New key: enforce bound, then grow/clean before inserting.
        if (maxEntries > 0 && size >= maxEntries)
            throw new IllegalStateException("LongIntMap full at " + maxEntries + " entries");
        if ((size + tombs + 1) * 10L > keys.length * 7L) {
            rehash(size * 10L > keys.length * 5L ? grownCapacity() : keys.length);
            i = hash(key) & mask;
            while (state[i] == USED) i = (i + 1) & mask;
            firstTomb = -1;
        }
        int at = firstTomb >= 0 ? firstTomb : i;
        if (firstTomb >= 0) tombs--;
        state[at] = USED;
        keys[at] = key;
        values[at] = value;
        size++;
        return def;
    }

    /** Adds {@code delta} to the stored value (starting from {@code def} if absent) in one probe. */
    public int addTo(long key, int delta, int def) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) {
                put(key, def + delta, def);
                return def + delta;
            }
            if (s == USED && keys[i] == key) {
                int next = values[i] + delta;
                values[i] = next;
                return next;
            }
            i = (i + 1) & mask;
        }
    }

    public boolean remove(long key) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) return false;
            if (s == USED && keys[i] == key) {
                state[i] = TOMB;
                size--;
                tombs++;
                return true;
            }
            i = (i + 1) & mask;
        }
    }

    public void clear() {
        Arrays.fill(state, EMPTY);
        size = 0;
        tombs = 0;
    }

    /** Shrinks the table to the smallest capacity holding the live entries; also drops tombstones. */
    public void trimToSize() {
        int cap = capacityFor(size);
        if (cap < keys.length || tombs > 0) rehash(cap);
    }

    /** Visits entries without allocating an iterator. Do not mutate during the visit. */
    public void forEach(LongIntConsumer c) {
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED) c.accept(keys[i], values[i]);
    }

    public interface LongIntConsumer { void accept(long key, int value); }

    private int grownCapacity() {
        if (keys.length >= MAX_CAPACITY)
            throw new IllegalStateException("LongIntMap table at max capacity");
        return keys.length << 1;
    }

    private void rehash(int cap) {
        long[] ok = keys;
        int[] ov = values;
        byte[] os = state;
        keys = new long[cap];
        values = new int[cap];
        state = new byte[cap];
        mask = cap - 1;
        size = 0;
        tombs = 0;
        for (int i = 0; i < ok.length; i++) {
            if (os[i] != USED) continue;
            int at = hash(ok[i]) & mask;
            while (state[at] == USED) at = (at + 1) & mask;
            state[at] = USED;
            keys[at] = ok[i];
            values[at] = ov[i];
            size++;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LongIntMap other)) return false;
        if (size != other.size) return false;
        for (int i = 0; i < keys.length; i++) {
            if (state[i] != USED) continue;
            if (!other.containsKey(keys[i]) || other.get(keys[i], 0) != values[i]) return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        int h = 0;
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED) h += (int) (keys[i] ^ (keys[i] >>> 32)) ^ values[i];
        return h;
    }
}
