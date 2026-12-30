package com.arzh.vexor.chroniccompact;

import java.util.Arrays;

/**
 * Reusable per-thread scratch arrays so hot paths stop allocating
 * temporaries. Borrow, use, and do not retain references across calls on
 * the same thread.
 *
 * <p>Growth is hard-capped ({@link #MAX_INTS}/{@link #MAX_LONGS}/
 * {@link #MAX_BYTES}): a request past the cap throws
 * {@link IllegalArgumentException} instead of pinning an unbounded array on
 * the thread forever — callers with a genuinely huge one-off need should
 * allocate their own array and let it be collected. Call
 * {@link #releaseOversized(int, int)} on idle/pressure to hand the spare
 * capacity back.
 */
public final class ScratchBuffers {
    public static final int MAX_INTS = 1 << 23;   // 32 MiB
    public static final int MAX_LONGS = 1 << 23;  // 64 MiB
    public static final int MAX_BYTES = 1 << 25;  // 32 MiB

    private static final ThreadLocal<ScratchBuffers> LOCAL =
            ThreadLocal.withInitial(ScratchBuffers::new);

    private int[] ints = new int[256];
    private long[] longs = new long[256];
    private byte[] bytes = new byte[1024];

    private ScratchBuffers() {}

    public static ScratchBuffers current() { return LOCAL.get(); }

    public int[] ints(int minLength) {
        if (minLength < 0) throw new IllegalArgumentException("minLength " + minLength);
        if (ints.length < minLength) ints = new int[grow(ints.length, minLength, MAX_INTS)];
        return ints;
    }

    public long[] longs(int minLength) {
        if (minLength < 0) throw new IllegalArgumentException("minLength " + minLength);
        if (longs.length < minLength) longs = new long[grow(longs.length, minLength, MAX_LONGS)];
        return longs;
    }

    public byte[] bytes(int minLength) {
        if (minLength < 0) throw new IllegalArgumentException("minLength " + minLength);
        if (bytes.length < minLength) bytes = new byte[grow(bytes.length, minLength, MAX_BYTES)];
        return bytes;
    }

    /** Zeroes the first {@code length} ints of the scratch array (scratch is dirty by design). */
    public int[] intsZeroed(int length) {
        int[] a = ints(length);
        Arrays.fill(a, 0, length, 0);
        return a;
    }

    /** Zeroes the first {@code length} longs of the scratch array. */
    public long[] longsZeroed(int length) {
        long[] a = longs(length);
        Arrays.fill(a, 0, length, 0L);
        return a;
    }

    /** Zeroes the first {@code length} bytes of the scratch array. */
    public byte[] bytesZeroed(int length) {
        byte[] a = bytes(length);
        Arrays.fill(a, 0, length, (byte) 0);
        return a;
    }

    /**
     * Shrinks any scratch array larger than the given element counts back
     * to that size, releasing the spare capacity. Counts must be
     * non-negative; zero is allowed (next borrow regrows from scratch).
     */
    public void releaseOversized(int maxInts, int maxBytes) {
        if (maxInts < 0 || maxBytes < 0)
            throw new IllegalArgumentException("maxInts=" + maxInts + " maxBytes=" + maxBytes);
        if (ints.length > maxInts) ints = new int[maxInts];
        if (longs.length > maxInts) longs = new long[maxInts];
        if (bytes.length > maxBytes) bytes = new byte[maxBytes];
    }

    /** Rough retained bytes of the three scratch arrays (excludes object headers). */
    public long retainedBytes() {
        return 4L * ints.length + 8L * longs.length + bytes.length;
    }

    private static int grow(int cur, int need, int cap) {
        if (need < 0 || need > cap)
            throw new IllegalArgumentException(
                    "scratch request " + need + " exceeds cap " + cap
                            + "; allocate a dedicated array instead");
        long n = Math.max(cur, 16);
        while (n < need) n = n + (n >> 1) + 1;
        return (int) Math.min(n, cap);
    }
}
