package com.arzh.vexor.chroniccompact;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Interns immutable descriptors to dense int ids (0..n-1) and back. Equal
 * values share one id and one stored instance, so hot data stores the int,
 * not the object. Only intern immutable values.
 *
 * <p>Storage is an open-addressing table ({@code T[]} keys + {@code int[]}
 * ids, load factor 0.7) plus a dense {@code T[]} by id — no
 * {@code HashMap} node and no boxed {@code Integer} per entry, roughly
 * 8 bytes of table per slot (compressed reference + int id) instead of a
 * ~32-byte node plus a 16-byte box. There are no deletions except
 * {@link #clear()}, so no tombstones are needed.
 *
 * <p>Bounded: interning is a leak by design if fed unbounded input, so the
 * default cap is {@link #DEFAULT_MAX_ENTRIES}; pass a larger cap to the
 * constructor if a registry genuinely needs it. Interning a <em>new</em>
 * value past the cap throws {@link IllegalStateException}; already-interned
 * values keep returning their id.
 *
 * <p>Synchronized: safe to share, but prefer confining lookups to
 * setup/reload. Identity semantics for equals/hashCode (two interners with
 * the same values are not equal; their ids are only meaningful per instance).
 */
public final class IdInterner<T> {
    public static final int DEFAULT_MAX_ENTRIES = 1 << 20;

    private T[] tableKeys;
    private int[] tableIds;
    private T[] values;
    private int size, mask, threshold;
    private final int maxEntries;

    public IdInterner() { this(64, DEFAULT_MAX_ENTRIES); }

    public IdInterner(int maxEntries) { this(64, maxEntries); }

    @SuppressWarnings("unchecked")
    public IdInterner(int expected, int maxEntries) {
        if (maxEntries <= 0)
            throw new IllegalArgumentException("maxEntries must be positive: " + maxEntries);
        int cap = LongIntMap.capacityFor(expected);
        tableKeys = (T[]) new Object[cap];
        tableIds = new int[cap];
        values = (T[]) new Object[Math.max(16, Math.min(expected, 1024))];
        mask = cap - 1;
        threshold = (int) (cap * 0.7);
        this.maxEntries = maxEntries;
    }

    public synchronized int intern(T value) {
        Objects.requireNonNull(value, "value");
        int i = hash(value) & mask;
        while (true) {
            T k = tableKeys[i];
            if (k == null) break;
            if (k.equals(value)) return tableIds[i];
            i = (i + 1) & mask;
        }
        if (size >= maxEntries)
            throw new IllegalStateException("IdInterner full at " + maxEntries + " entries");
        if (size + 1 > threshold) {
            growTable();
            i = hash(value) & mask;
            while (tableKeys[i] != null) i = (i + 1) & mask;
        }
        if (size == values.length)
            values = Arrays.copyOf(values, values.length + (values.length >> 1) + 1);
        int fresh = size++;
        values[fresh] = value;
        tableKeys[i] = value;
        tableIds[i] = fresh;
        return fresh;
    }

    /** Id of an already-interned value, or -1. Never creates an entry. Null maps to -1. */
    public synchronized int idOf(T value) {
        if (value == null) return -1;
        int i = hash(value) & mask;
        while (true) {
            T k = tableKeys[i];
            if (k == null) return -1;
            if (k.equals(value)) return tableIds[i];
            i = (i + 1) & mask;
        }
    }

    public synchronized T value(int id) {
        if (id < 0 || id >= size)
            throw new IndexOutOfBoundsException("id " + id + " of " + size);
        return values[id];
    }

    public synchronized int size() { return size; }

    public int maxEntries() { return maxEntries; }

    /** Snapshot copy of values in id order; mutating it does not affect the interner. */
    public synchronized List<T> values() {
        return List.copyOf(Arrays.asList(Arrays.copyOf(values, size)));
    }

    /**
     * Rough retained bytes of the table/id arrays at current capacity,
     * assuming 4-byte compressed references (excludes the interned objects
     * themselves and object headers).
     */
    public synchronized long retainedBytes() {
        return 4L * tableKeys.length + 4L * tableIds.length + 4L * values.length;
    }

    /** Drops all ids and releases the stored references. Existing int ids become invalid: only call on full reload/world change. */
    public synchronized void clear() {
        Arrays.fill(tableKeys, null);
        Arrays.fill(values, 0, size, null);
        size = 0;
    }

    private static int hash(Object v) {
        int h = v.hashCode();
        h ^= h >>> 16;
        h *= 0x7feb352d;
        h ^= h >>> 15;
        return h;
    }

    @SuppressWarnings("unchecked")
    private void growTable() {
        if (tableKeys.length >= (1 << 30))
            throw new IllegalStateException("IdInterner table at max capacity");
        T[] ok = tableKeys;
        int[] oi = tableIds;
        int cap = ok.length << 1;
        tableKeys = (T[]) new Object[cap];
        tableIds = new int[cap];
        mask = cap - 1;
        threshold = (int) (cap * 0.7);
        for (int j = 0; j < ok.length; j++) {
            T k = ok[j];
            if (k == null) continue;
            int i = hash(k) & mask;
            while (tableKeys[i] != null) i = (i + 1) & mask;
            tableKeys[i] = k;
            tableIds[i] = oi[j];
        }
    }
}
