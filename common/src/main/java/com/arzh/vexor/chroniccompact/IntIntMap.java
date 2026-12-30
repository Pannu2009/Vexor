package com.arzh.vexor.chroniccompact;

import java.util.Arrays;

/**
 * Open-addressing int-&gt;int map (linear probing, power-of-two table, load
 * factor 0.7). No boxing, no per-entry objects: 9 retained bytes per slot
 * (4 key + 4 value + 1 state) versus a boxed {@code HashMap<Integer,Integer>}
 * node plus two wrapper objects per entry. Missing keys return the
 * caller-supplied default. Deletion uses tombstones; the table rehashes
 * when tombstones dominate and shrinks on {@link #trimToSize()}.
 *
 * <p>Bounded variant: {@link #IntIntMap(int, int)} caps the entry count;
 * inserting a <em>new</em> key past the cap throws
 * {@link IllegalStateException}, overwriting an existing key always works.
 * The default constructor is unbounded (caller owns growth) but table size
 * is capped at 2^30 slots instead of overflowing.
 *
 * <p>Not thread-safe. {@link #equals}/{@link #hashCode} are content-based
 * and order-independent (Map-style sum of {@code key ^ value}).
 */
public final class IntIntMap {
    private static final byte EMPTY = 0, USED = 1, TOMB = 2;
    private static final int MAX_CAPACITY = 1 << 30;

    private int[] keys, values;
    private byte[] state;
    private int size, tombs, mask;
    private final int maxEntries; // <= 0 means unbounded

    public IntIntMap() { this(64, 0); }
    public IntIntMap(int expected) { this(expected, 0); }

    public IntIntMap(int expected, int maxEntries) {
        int cap = LongIntMap.capacityFor(expected);
        keys = new int[cap];
        values = new int[cap];
        state = new byte[cap];
        mask = cap - 1;
        this.maxEntries = maxEntries;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public int capacity() { return keys.length; }
    public int maxEntries() { return maxEntries; }

    /** Rough retained bytes of the table arrays (excludes object headers). */
    public long retainedBytes() {
        return 4L * keys.length + 4L * values.length + state.length;
    }

    private static int hash(int k) {
        k ^= k >>> 16;
        k *= 0x7feb352d;
        k ^= k >>> 15;
        return k;
    }

    public int get(int key, int def) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) return def;
            if (s == USED && keys[i] == key) return values[i];
            i = (i + 1) & mask;
        }
    }

    public boolean containsKey(int key) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) return false;
            if (s == USED && keys[i] == key) return true;
            i = (i + 1) & mask;
        }
    }

    /** @return previous value, or {@code def} if absent. */
    public int put(int key, int value, int def) {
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
        if (maxEntries > 0 && size >= maxEntries)
            throw new IllegalStateException("IntIntMap full at " + maxEntries + " entries");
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
    public int addTo(int key, int delta, int def) {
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

    public boolean remove(int key) {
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
        int cap = LongIntMap.capacityFor(size);
        if (cap < keys.length || tombs > 0) rehash(cap);
    }

    /** Visits entries without allocating an iterator. Do not mutate during the visit. */
    public void forEach(IntIntConsumer c) {
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED) c.accept(keys[i], values[i]);
    }

    public interface IntIntConsumer { void accept(int key, int value); }

    private int grownCapacity() {
        if (keys.length >= MAX_CAPACITY)
            throw new IllegalStateException("IntIntMap table at max capacity");
        return keys.length << 1;
    }

    private void rehash(int cap) {
        int[] ok = keys, ov = values;
        byte[] os = state;
        keys = new int[cap];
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
        if (!(o instanceof IntIntMap other)) return false;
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
            if (state[i] == USED) h += keys[i] ^ values[i];
        return h;
    }
}
