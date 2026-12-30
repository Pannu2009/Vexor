package com.arzh.vexor.chronictick.util;

/**
 * Packed-long position encoding (spec section 7.3): block, chunk and
 * section coordinates in a single {@code long} so hot paths can key
 * primitive collections instead of allocating position objects.
 *
 * <p>Block layout (this module's own choice): 26 bits X, 26 bits Z,
 * 12 bits Y, each two's-complement sign-extended on unpack. Valid
 * ranges are X/Z in [-33,554,432, 33,554,431] and Y in [-2048, 2047];
 * {@link #packBlock} rejects out-of-range input instead of silently
 * wrapping it into a different position.
 */
public final class PackedPos {

    public static final int BLOCK_XZ_MIN = -(1 << 25);
    public static final int BLOCK_XZ_MAX = (1 << 25) - 1;
    public static final int BLOCK_Y_MIN = -(1 << 11);
    public static final int BLOCK_Y_MAX = (1 << 11) - 1;

    private PackedPos() {
    }

    // ---- block positions -------------------------------------------------

    public static long packBlock(int x, int y, int z) {
        if (x < BLOCK_XZ_MIN || x > BLOCK_XZ_MAX
                || z < BLOCK_XZ_MIN || z > BLOCK_XZ_MAX
                || y < BLOCK_Y_MIN || y > BLOCK_Y_MAX) {
            throw new IllegalArgumentException(
                    "block position out of packable range: " + x + ", " + y + ", " + z);
        }
        return ((long) (x & 0x3FF_FFFF) << 38)
                | ((long) (z & 0x3FF_FFFF) << 12)
                | (y & 0xFFF);
    }

    public static int blockX(long packed) {
        return (int) (packed >> 38);
    }

    public static int blockZ(long packed) {
        return (int) ((packed << 26) >> 38);
    }

    public static int blockY(long packed) {
        return (int) ((packed << 52) >> 52);
    }

    /** Packed neighbour: unpack, offset, repack (range-checked). */
    public static long offsetBlock(long packed, int dx, int dy, int dz) {
        return packBlock(blockX(packed) + dx, blockY(packed) + dy, blockZ(packed) + dz);
    }

    public static int manhattanDistance(long a, long b) {
        return Math.abs(blockX(a) - blockX(b))
                + Math.abs(blockY(a) - blockY(b))
                + Math.abs(blockZ(a) - blockZ(b));
    }

    // ---- chunk / section coordinates -------------------------------------

    /** Chunk coordinate containing a block coordinate (floor division by 16). */
    public static int blockToChunk(int blockCoord) {
        return blockCoord >> 4;
    }

    /** Offset of a block coordinate inside its chunk, in [0, 15]. */
    public static int offsetInChunk(int blockCoord) {
        return blockCoord & 15;
    }

    /** Two 32-bit chunk coordinates in one long (full int range each). */
    public static long packChunk(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFF_FFFFL);
    }

    public static int chunkX(long packed) {
        return (int) (packed >> 32);
    }

    public static int chunkZ(long packed) {
        return (int) packed;
    }

    public static long chunkOfBlock(int blockX, int blockZ) {
        return packChunk(blockToChunk(blockX), blockToChunk(blockZ));
    }

    /**
     * Section coordinate (16x16x16 cell) packed as 22 bits X, 22 bits Z,
     * 20 bits Y. Covers chunk X/Z in [-2,097,152, 2,097,151] and section
     * Y in [-524,288, 524,287], far beyond any real world height.
     */
    public static long packSection(int sectionX, int sectionY, int sectionZ) {
        if (sectionX < -(1 << 21) || sectionX >= (1 << 21)
                || sectionZ < -(1 << 21) || sectionZ >= (1 << 21)
                || sectionY < -(1 << 19) || sectionY >= (1 << 19)) {
            throw new IllegalArgumentException(
                    "section out of packable range: " + sectionX + ", " + sectionY + ", " + sectionZ);
        }
        return ((long) (sectionX & 0x3F_FFFF) << 42)
                | ((long) (sectionZ & 0x3F_FFFF) << 20)
                | (sectionY & 0xF_FFFF);
    }

    public static int sectionX(long packed) {
        return (int) (packed >> 42);
    }

    public static int sectionZ(long packed) {
        return (int) ((packed << 22) >> 42);
    }

    public static int sectionY(long packed) {
        return (int) ((packed << 44) >> 44);
    }

    /** Section containing a block position. */
    public static long sectionOfBlock(int blockX, int blockY, int blockZ) {
        return packSection(blockToChunk(blockX), blockY >> 4, blockToChunk(blockZ));
    }
}
