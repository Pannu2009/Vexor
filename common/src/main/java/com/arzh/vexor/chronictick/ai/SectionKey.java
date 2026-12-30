package com.arzh.vexor.chronictick.ai;

/**
 * Identity of one 16x16x16 section of a world. Coordinates are section
 * coordinates, derived with floor division so negative positions land in the
 * correct section (for example block -1 is in section -1, not section 0).
 *
 * <p>A section key alone does not identify a place across worlds: callers
 * that cache across dimensions must keep one structure per dimension or add
 * dimension identity to their own key (spec section 4.2).
 */
public record SectionKey(int x, int y, int z) {

    public static final int SECTION_SIZE = 16;

    public static SectionKey ofBlock(int blockX, int blockY, int blockZ) {
        return new SectionKey(
                Math.floorDiv(blockX, SECTION_SIZE),
                Math.floorDiv(blockY, SECTION_SIZE),
                Math.floorDiv(blockZ, SECTION_SIZE));
    }

    public static SectionKey ofPosition(double x, double y, double z) {
        return ofBlock(floorToInt(x), floorToInt(y), floorToInt(z));
    }

    static int floorToInt(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("position must be finite: " + value);
        }
        double floored = Math.floor(value);
        if (floored < Integer.MIN_VALUE || floored > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("position out of range: " + value);
        }
        return (int) floored;
    }
}
