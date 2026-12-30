package com.arzh.vexor.cullforge.utils;

public class BitUtils {
    public static final byte ALL_DIRECTIONS = 63;

    private static long parseBits(String text, int shiftMask) {
        long result = 0L;
        for (int position = 0; position < text.length(); position++) {
            char digit = text.charAt(position);
            if (digit == '1') {
                result |= 1L << (position & shiftMask);
            } else if (digit != '0') {
                throw new IllegalArgumentException("Invalid character: " + digit);
            }
        }
        return result;
    }

    public static byte set(byte bits, int index) {
        return (byte) (bits | (1 << index));
    }

    public static byte unset(byte bits, int index) {
        return (byte) (bits & ~(1 << index));
    }

    public static boolean get(byte bits, int index) {
        return (bits & (1 << index)) != 0;
    }

    public static byte fromStringByte(String str) {
        return (byte) parseBits(str, 31);
    }

    public static short set(short bits, int index) {
        return (short) (bits | (1 << index));
    }

    public static short unset(short bits, int index) {
        return (short) (bits & ~(1 << index));
    }

    public static boolean get(short bits, int index) {
        return (bits & (1 << index)) != 0;
    }

    public static short fromStringShort(String str) {
        return (short) parseBits(str, 31);
    }

    public static int set(int bits, int index) {
        return bits | (1 << index);
    }

    public static int unset(int bits, int index) {
        return bits & ~(1 << index);
    }

    public static boolean get(int bits, int index) {
        return (bits & (1 << index)) != 0;
    }

    public static int fromStringInt(String str) {
        return (int) parseBits(str, 31);
    }

    public static long set(long bits, int index) {
        return bits | (1L << index);
    }

    public static long unset(long bits, int index) {
        return bits & ~(1L << index);
    }

    public static boolean get(long bits, int index) {
        return (bits & (1L << index)) != 0;
    }

    public static long fromStringLong(String str) {
        return parseBits(str, 63);
    }
}
