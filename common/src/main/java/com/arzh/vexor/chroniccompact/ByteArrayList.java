package com.arzh.vexor.chroniccompact;

import java.util.Arrays;
import java.util.Objects;

/**
 * Growable primitive byte list: no boxing, for building cold byte payloads
 * (varint streams, packed metadata) without pre-sizing a worst-case buffer.
 * Used internally by {@link VarintCodec#encodeDeltas(int[])}.
 *
 * <p>Bounded variant: {@link #ByteArrayList(int, int)} caps the size;
 * adding past the cap throws {@link IllegalStateException}. The default
 * constructor is unbounded (caller owns growth) with overflow-safe growth.
 *
 * <p>Not thread-safe. {@link #equals}/{@link #hashCode} follow List
 * semantics over the live elements (same class only).
 */
public final class ByteArrayList {
    private static final int MAX_ARRAY = Integer.MAX_VALUE - 8;

    private byte[] data;
    private int size;
    private final int maxSize; // <= 0 means unbounded

    public ByteArrayList() { this(16, 0); }

    public ByteArrayList(int capacity) { this(capacity, 0); }

    public ByteArrayList(int capacity, int maxSize) {
        if (capacity < 0) throw new IllegalArgumentException("capacity " + capacity);
        data = new byte[capacity];
        this.maxSize = maxSize;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public int capacity() { return data.length; }
    public int maxSize() { return maxSize; }

    /** Rough retained bytes of the backing array (excludes object headers). */
    public long retainedBytes() { return data.length; }

    public void add(byte v) {
        checkRoom(1);
        ensure(size + 1);
        data[size++] = v;
    }

    public void addAll(byte[] vs) {
        Objects.requireNonNull(vs, "vs");
        addAll(vs, 0, vs.length);
    }

    public void addAll(byte[] vs, int off, int len) {
        Objects.requireNonNull(vs, "vs");
        Objects.checkFromIndexSize(off, len, vs.length);
        checkRoom(len);
        ensure(size + len);
        System.arraycopy(vs, off, data, size, len);
        size += len;
    }

    public byte get(int i) { check(i); return data[i]; }

    public byte set(int i, byte v) {
        check(i);
        byte old = data[i];
        data[i] = v;
        return old;
    }

    public byte removeLast() {
        if (size == 0) throw new IndexOutOfBoundsException("empty");
        return data[--size];
    }

    /** Ordered removal: shifts the tail left, preserving order. O(n). */
    public byte removeAt(int i) {
        check(i);
        byte v = data[i];
        int tail = size - i - 1;
        if (tail > 0) System.arraycopy(data, i + 1, data, i, tail);
        size--;
        return v;
    }

    /** Swap-with-last removal: O(1), does not preserve order. */
    public byte swapRemove(int i) {
        check(i);
        byte v = data[i];
        data[i] = data[--size];
        return v;
    }

    public boolean contains(byte v) { return indexOf(v) >= 0; }

    public int indexOf(byte v) {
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

    public byte[] toArray() { return Arrays.copyOf(data, size); }

    /** Live backing array (length may exceed size). For hot loops only; do not retain across adds. */
    public byte[] raw() { return data; }

    private void checkRoom(int adding) {
        if (maxSize > 0 && adding > maxSize - size)
            throw new IllegalStateException("ByteArrayList full at " + maxSize + " elements");
    }

    private void ensure(int need) {
        if (need <= data.length) return;
        if (need < 0 || need > MAX_ARRAY) throw new OutOfMemoryError("ByteArrayList too large");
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
        if (!(o instanceof ByteArrayList other)) return false;
        return size == other.size
                && Arrays.equals(data, 0, size, other.data, 0, other.size);
    }

    @Override
    public int hashCode() {
        int h = 1;
        for (int i = 0; i < size; i++) h = 31 * h + data[i];
        return h;
    }
}
