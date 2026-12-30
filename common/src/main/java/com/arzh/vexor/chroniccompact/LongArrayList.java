package com.arzh.vexor.chroniccompact;

import java.util.Arrays;
import java.util.Objects;

/**
 * Growable primitive long list: 8 bytes per element, no boxing. Typical use:
 * packed positions awaiting processing.
 *
 * <p>Bounded variant: {@link #LongArrayList(int, int)} caps the size; adding
 * past the cap throws {@link IllegalStateException}. The default constructor
 * is unbounded (caller owns growth) with overflow-safe growth.
 *
 * <p>Not thread-safe. {@link #equals}/{@link #hashCode} follow List
 * semantics over the live elements (same class only).
 */
public final class LongArrayList {
    private static final int MAX_ARRAY = Integer.MAX_VALUE - 8;

    private long[] data;
    private int size;
    private final int maxSize; // <= 0 means unbounded

    public LongArrayList() { this(16, 0); }
    public LongArrayList(int capacity) { this(capacity, 0); }

    public LongArrayList(int capacity, int maxSize) {
        if (capacity < 0) throw new IllegalArgumentException("capacity " + capacity);
        data = new long[capacity];
        this.maxSize = maxSize;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public int capacity() { return data.length; }
    public int maxSize() { return maxSize; }

    /** Rough retained bytes of the backing array (excludes object headers). */
    public long retainedBytes() { return 8L * data.length; }

    public void add(long v) {
        checkRoom(1);
        ensure(size + 1);
        data[size++] = v;
    }

    public void addAll(long[] vs) {
        Objects.requireNonNull(vs, "vs");
        checkRoom(vs.length);
        ensure(size + vs.length);
        System.arraycopy(vs, 0, data, size, vs.length);
        size += vs.length;
    }

    public void addAll(LongArrayList other) {
        Objects.requireNonNull(other, "other");
        checkRoom(other.size);
        ensure(size + other.size);
        System.arraycopy(other.data, 0, data, size, other.size);
        size += other.size;
    }

    public long get(int i) { check(i); return data[i]; }

    public long set(int i, long v) {
        check(i);
        long old = data[i];
        data[i] = v;
        return old;
    }

    public long removeLast() {
        if (size == 0) throw new IndexOutOfBoundsException("empty");
        return data[--size];
    }

    /** Ordered removal: shifts the tail left, preserving order. O(n). */
    public long removeAt(int i) {
        check(i);
        long v = data[i];
        int tail = size - i - 1;
        if (tail > 0) System.arraycopy(data, i + 1, data, i, tail);
        size--;
        return v;
    }

    /** Swap-with-last removal: O(1), does not preserve order. */
    public long swapRemove(int i) {
        check(i);
        long v = data[i];
        data[i] = data[--size];
        return v;
    }

    public boolean contains(long v) { return indexOf(v) >= 0; }

    public int indexOf(long v) {
        for (int i = 0; i < size; i++) if (data[i] == v) return i;
        return -1;
    }

    public void clear() { size = 0; }

    public void trimToSize() {
        if (data.length > size) data = Arrays.copyOf(data, size);
    }

    public void ensureCapacity(int minCapacity) {
        if (minCapacity > 0) ensure(minCapacity);
    }

    public long[] toArray() { return Arrays.copyOf(data, size); }

    /** Live backing array (length may exceed size). For hot loops only; do not retain across adds. */
    public long[] raw() { return data; }

    public void sort() { Arrays.sort(data, 0, size); }

    private void checkRoom(int adding) {
        if (maxSize > 0 && adding > maxSize - size)
            throw new IllegalStateException("LongArrayList full at " + maxSize + " elements");
    }

    private void ensure(int need) {
        if (need <= data.length) return;
        if (need < 0 || need > MAX_ARRAY) throw new OutOfMemoryError("LongArrayList too large");
        int grown = data.length == 0 ? 16 : data.length + (data.length >> 1) + 1;
        if (grown < 0 || grown > MAX_ARRAY) grown = MAX_ARRAY;
        data = Arrays.copyOf(data, Math.max(need, grown));
    }

    private void check(int i) {
        if (i < 0 || i >= size) throw new IndexOutOfBoundsException(i + " of " + size);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LongArrayList other)) return false;
        return size == other.size
                && Arrays.equals(data, 0, size, other.data, 0, other.size);
    }

    @Override
    public int hashCode() {
        int h = 1;
        for (int i = 0; i < size; i++) h = 31 * h + (int) (data[i] ^ (data[i] >>> 32));
        return h;
    }
}
