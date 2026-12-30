package com.arzh.vexor.dynamicfix.render.font;

import net.minecraft.client.gui.font.providers.UnihexProvider;

import java.lang.reflect.Array;

/**
 * Packs the sixteen rows of a unihex glyph into longs: eight bytes per long
 * for byte glyphs, four shorts per long for short glyphs. Rows are read back
 * shifted into the high bits, exactly as the unpacked arrays presented them.
 */
public final class CompactUnihexContents {
    private static final int ROWS = 16;

    private CompactUnihexContents() {
    }

    private static long packBytes(byte[] rows, int firstRow) {
        long packed = 0;
        for (int slot = 7; slot >= 0; slot--) {
            packed = (packed << 8) | (rows[firstRow + slot] & 0xFFL);
        }
        return packed;
    }

    private static long packShorts(short[] rows, int firstRow) {
        long packed = 0;
        for (int slot = 3; slot >= 0; slot--) {
            packed = (packed << 16) | (rows[firstRow + slot] & 0xFFFFL);
        }
        return packed;
    }

    private static void checkRowIndex(int index) {
        if (index < 0 || index >= ROWS) {
            throw new ArrayIndexOutOfBoundsException();
        }
    }

    /** Debug aid: confirms every packed row round-trips to its original value. */
    static void verifyRoundTrip(Object originalRows, UnihexProvider.LineData packed, int shift) {
        for (int row = 0; row < ROWS; row++) {
            int expected = Array.getInt(originalRows, row) << shift;
            int actual = packed.line(row);
            if (expected != actual) {
                throw new AssertionError("Value at index %d differs. Expected %08x, got %08x"
                        .formatted(row, expected, actual));
            }
        }
    }

    public static class Bytes implements UnihexProvider.LineData {
        private final long lowHalf;
        private final long highHalf;

        public Bytes(byte[] contents) {
            this.lowHalf = packBytes(contents, 0);
            this.highHalf = packBytes(contents, 8);
        }

        @Override
        public int line(int index) {
            checkRowIndex(index);
            long half = index < 8 ? lowHalf : highHalf;
            int slot = index & 7;
            return (int) ((half >>> (slot * 8)) & 0xFF) << 24;
        }

        @Override
        public int bitWidth() {
            return 8;
        }
    }

    public static class Shorts implements UnihexProvider.LineData {
        private final long[] quarters = new long[4];

        public Shorts(short[] contents) {
            for (int quarter = 0; quarter < quarters.length; quarter++) {
                quarters[quarter] = packShorts(contents, quarter * 4);
            }
        }

        @Override
        public int line(int index) {
            checkRowIndex(index);
            long quarter = quarters[index >>> 2];
            int slot = index & 3;
            return (int) ((quarter >>> (slot * 16)) & 0xFFFF) << 16;
        }

        @Override
        public int bitWidth() {
            return 16;
        }
    }
}
