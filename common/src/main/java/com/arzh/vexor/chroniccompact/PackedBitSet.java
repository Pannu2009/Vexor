package com.arzh.vexor.chroniccompact;

import java.util.Arrays;

/**
 * Fixed-capacity bit set: one bit per boolean in a {@code long[]} instead of
 * a {@code boolean[]} (1 byte each, 8x larger) or a
 * {@code List<Boolean>} (a reference plus a boxed object per element).
 * Typical use: per-section/per-entity flags indexed by dense id, where the
 * capacity is known up front (section count, palette size, ...).
 *
 * <p>Capacity is a hard bound: indexes outside {@code [0, capacity)} throw
 * {@link IndexOutOfBoundsException} rather than silently growing. Grow
 * explicitly with {@link #ensureCapacity(int)} when the id space expands.
 * Bits past the capacity in the last word are always kept zero, so
 * {@link #cardinality()}, {@link #equals} and {@link #hashCode} never see
 * phantom bits.
 *
 * <p>Not thread-safe. Binary ops require equal capacities so a size bug in
 * the caller fails loudly instead of truncating flags.
 */
public final class PackedBitSet {
    /** 2^30 bits = 128 MiB retained; anything larger is a caller bug, not a flag set. */
    public static final int MAX_BITS = 1 << 30;

    private long[] words;
    private int capacity;

    public PackedBitSet(int capacityBits) {
        checkCapacity(capacityBits);
        capacity = capacityBits;
        words = new long[wordCount(capacityBits)];
    }

    private static void checkCapacity(int bits) {
        if (bits < 0 || bits > MAX_BITS)
            throw new IllegalArgumentException("capacityBits " + bits);
    }

    private static int wordCount(int bits) { return (bits + 63) >>> 6; }

    public int capacity() { return capacity; }

    /** Rough retained bytes of the backing words (excludes object headers). */
    public long retainedBytes() { return 8L * words.length; }

    /** Grows capacity to at least {@code capacityBits}, preserving all bits. Never shrinks. */
    public void ensureCapacity(int capacityBits) {
        checkCapacity(capacityBits);
        if (capacityBits <= capacity) return;
        words = Arrays.copyOf(words, wordCount(capacityBits));
        capacity = capacityBits;
    }

    public boolean get(int index) {
        check(index);
        return (words[index >>> 6] & (1L << (index & 63))) != 0;
    }

    public void set(int index, boolean value) {
        check(index);
        if (value) words[index >>> 6] |= 1L << (index & 63);
        else words[index >>> 6] &= ~(1L << (index & 63));
    }

    public void set(int index) { set(index, true); }

    public void clear(int index) { set(index, false); }

    public void flip(int index) {
        check(index);
        words[index >>> 6] ^= 1L << (index & 63);
    }

    public void clearAll() { Arrays.fill(words, 0L); }

    public boolean isEmpty() {
        for (long w : words) if (w != 0) return false;
        return true;
    }

    public int cardinality() {
        int n = 0;
        for (long w : words) n += Long.bitCount(w);
        return n;
    }

    /** First set bit at or after {@code from}, or -1. {@code from} may equal capacity. */
    public int nextSetBit(int from) {
        if (from < 0 || from > capacity)
            throw new IndexOutOfBoundsException(from + " of " + capacity);
        if (from == capacity) return -1;
        int wi = from >>> 6;
        long w = words[wi] & (-1L << (from & 63));
        while (true) {
            if (w != 0) {
                int bit = (wi << 6) + Long.numberOfTrailingZeros(w);
                return bit < capacity ? bit : -1;
            }
            if (++wi >= words.length) return -1;
            w = words[wi];
        }
    }

    public void and(PackedBitSet other) {
        checkSameCapacity(other);
        for (int i = 0; i < words.length; i++) words[i] &= other.words[i];
    }

    public void or(PackedBitSet other) {
        checkSameCapacity(other);
        for (int i = 0; i < words.length; i++) words[i] |= other.words[i];
    }

    public void xor(PackedBitSet other) {
        checkSameCapacity(other);
        for (int i = 0; i < words.length; i++) words[i] ^= other.words[i];
    }

    /** {@code this &= ~other}: clears every bit set in {@code other}. */
    public void andNot(PackedBitSet other) {
        checkSameCapacity(other);
        for (int i = 0; i < words.length; i++) words[i] &= ~other.words[i];
    }

    /** Copy of the backing words; mutating it does not affect this set. */
    public long[] toLongArray() { return words.clone(); }

    private void checkSameCapacity(PackedBitSet other) {
        if (other == null) throw new NullPointerException("other");
        if (other.capacity != capacity)
            throw new IllegalArgumentException(
                    "capacity mismatch: " + capacity + " vs " + other.capacity);
    }

    private void check(int index) {
        if (index < 0 || index >= capacity)
            throw new IndexOutOfBoundsException(index + " of " + capacity);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PackedBitSet other)) return false;
        return capacity == other.capacity && Arrays.equals(words, other.words);
    }

    @Override
    public int hashCode() {
        return 31 * capacity + Arrays.hashCode(words);
    }
}
