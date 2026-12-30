package com.arzh.vexor.chroniccompact;

import java.util.Arrays;

/**
 * Open-addressing primitive int set: 5 retained bytes per slot (4 key + 1
 * state) at load factor 0.7, no boxed {@code Integer} or node per element.
 *
 * <p>Bounded variant: {@link #IntSet(int, int)} caps the entry count;
 * adding a <em>new</em> value past the cap throws
 * {@link IllegalStateException}, re-adding a present value still returns
 * {@code false}. The default constructor is unbounded (caller owns growth)
 * but table size is capped at 2^30 slots instead of overflowing.
 *
 * <p>Not thread-safe. {@link #equals}/{@link #hashCode} are content-based
 * and order-independent (Set-style sum of element hashes).
 */
public final class IntSet {
    private static final byte EMPTY = 0, USED = 1, TOMB = 2;
    private static final int MAX_CAPACITY = 1 << 30;

    private int[] keys;
    private byte[] state;
    private int size, tombs, mask;
    private final int maxEntries; // <= 0 means unbounded

    public IntSet() { this(64, 0); }
    public IntSet(int expected) { this(expected, 0); }

    public IntSet(int expected, int maxEntries) {
        int cap = LongIntMap.capacityFor(expected);
        keys = new int[cap];
        state = new byte[cap];
        mask = cap - 1;
        this.maxEntries = maxEntries;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public int capacity() { return keys.length; }
    public int maxEntries() { return maxEntries; }

    /** Rough retained bytes of the table arrays (excludes object headers). */
    public long retainedBytes() { return 4L * keys.length + state.length; }

    private static int hash(int k) {
        k ^= k >>> 16;
        k *= 0x7feb352d;
        k ^= k >>> 15;
        return k;
    }

    public boolean contains(int key) {
        int i = hash(key) & mask;
        while (true) {
            byte s = state[i];
            if (s == EMPTY) return false;
            if (s == USED && keys[i] == key) return true;
            i = (i + 1) & mask;
        }
    }

    /** @return true if the value was newly added. */
    public boolean add(int key) {
        int i = hash(key) & mask, firstTomb = -1;
        while (true) {
            byte s = state[i];
            if (s == USED && keys[i] == key) return false;
            if (s == TOMB && firstTomb < 0) firstTomb = i;
            if (s == EMPTY) break;
            i = (i + 1) & mask;
        }
        if (maxEntries > 0 && size >= maxEntries)
            throw new IllegalStateException("IntSet full at " + maxEntries + " entries");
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
        size++;
        return true;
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

    /** Copy of the live values, in table order (not sorted, not insertion order). */
    public int[] toArray() {
        int[] out = new int[size];
        int n = 0;
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED) out[n++] = keys[i];
        return out;
    }

    /** Visits values without allocating an iterator. Do not mutate during the visit. */
    public void forEach(IntConsumer c) {
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED) c.accept(keys[i]);
    }

    public interface IntConsumer { void accept(int value); }

    private int grownCapacity() {
        if (keys.length >= MAX_CAPACITY)
            throw new IllegalStateException("IntSet table at max capacity");
        return keys.length << 1;
    }

    private void rehash(int cap) {
        int[] ok = keys;
        byte[] os = state;
        keys = new int[cap];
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
            size++;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof IntSet other)) return false;
        if (size != other.size) return false;
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED && !other.contains(keys[i])) return false;
        return true;
    }

    @Override
    public int hashCode() {
        int h = 0;
        for (int i = 0; i < keys.length; i++)
            if (state[i] == USED) h += keys[i];
        return h;
    }
}
