package com.arzh.vexor.lightforge.common.util;

public final class IntegerUtil {

    public static final int HIGH_BIT_U32 = Integer.MIN_VALUE;
    public static final long HIGH_BIT_U64 = Long.MIN_VALUE;

    private IntegerUtil() {
    }

    public static int ceilLog2(int value) {
        if (value <= 1) {
            return 0;
        }
        return 32 - Integer.numberOfLeadingZeros(value - 1);
    }

    public static long ceilLog2(long value) {
        if (value <= 1L) {
            return 0L;
        }
        return 64L - Long.numberOfLeadingZeros(value - 1L);
    }

    public static int floorLog2(int value) {
        if (value <= 0) {
            return -1;
        }
        return 31 - Integer.numberOfLeadingZeros(value);
    }

    public static int floorLog2(long value) {
        if (value <= 0L) {
            return -1;
        }
        return 63 - Long.numberOfLeadingZeros(value);
    }

    public static int roundCeilLog2(int value) {
        return 1 << ceilLog2(value);
    }

    public static long roundCeilLog2(long value) {
        return 1L << ceilLog2(value);
    }

    public static int roundFloorLog2(int value) {
        return value <= 0 ? 0 : 1 << floorLog2(value);
    }

    public static long roundFloorLog2(long value) {
        return value <= 0L ? 0L : 1L << floorLog2(value);
    }

    public static boolean isPowerOfTwo(int n) {
        return n > 0 && (n & (n - 1)) == 0;
    }

    public static boolean isPowerOfTwo(long n) {
        return n > 0L && (n & (n - 1L)) == 0L;
    }

    public static int getTrailingBit(int n) {
        return n & -n;
    }

    public static long getTrailingBit(long n) {
        return n & -n;
    }

    public static int trailingZeros(int n) {
        return Integer.numberOfTrailingZeros(n);
    }

    public static int trailingZeros(long n) {
        return Long.numberOfTrailingZeros(n);
    }

    public static int getDivisorMultiple(long numbers) {
        return (int) (numbers & 0xFFFF_FFFFL);
    }

    public static int getDivisorShift(long numbers) {
        return (int) (numbers >>> 32);
    }

    public static long getDivisorNumbers(int d) {
        if (d <= 0) {
            throw new IllegalArgumentException("divisor must be positive: " + d);
        }
        int shift = ceilLog2(d);
        long multiple = ((1L << (32 + shift)) + d - 1L) / d;
        return (multiple & 0xFFFF_FFFFL) | ((long) shift << 32);
    }

    public static int branchlessAbs(int val) {
        int mask = val >> 31;
        return (val ^ mask) - mask;
    }

    public static long branchlessAbs(long val) {
        long mask = val >> 63;
        return (val ^ mask) - mask;
    }

    public static int hash0(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        return x;
    }

    public static int hash1(int x) {
        x ^= x >>> 17;
        x *= 0xed5ad4bb;
        x ^= x >>> 11;
        return x;
    }

    public static int hash2(int x) {
        x ^= x >>> 15;
        x *= 0x2c1b3c6d;
        x ^= x >>> 12;
        return x;
    }

    public static int hash3(int x) {
        x ^= x >>> 16;
        x *= 0x297a2d39;
        x ^= x >>> 15;
        return x;
    }

    public static long hash1(long x) {
        x ^= x >>> 33;
        x *= 0xff51afd7ed558ccdL;
        x ^= x >>> 33;
        return x;
    }

    public static long hash2(long x) {
        x ^= x >>> 29;
        x *= 0xbf58476d1ce4e5b9L;
        x ^= x >>> 32;
        return x;
    }

    public static long hash3(long x) {
        x ^= x >>> 31;
        x *= 0x94d049bb133111ebL;
        x ^= x >>> 30;
        return x;
    }
}
