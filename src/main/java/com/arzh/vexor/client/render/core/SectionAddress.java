package com.arzh.vexor.client.render.core;

/**
 * Address of one 16x16x16-block section in section coordinates.
 *
 * <p>Section coordinates are block coordinates divided by 16 (Minecraft world
 * structure). The block origin of a section is therefore {@code coord << 4}.
 * This type is the only place that conversion is defined for addressing;
 * geometry itself never carries an origin (see {@link LocalQuad}).
 */
public record SectionAddress(int sx, int sy, int sz) {

    /** Blocks per section edge. Minecraft sections are 16 blocks. */
    public static final int SECTION_SIZE = 16;

    // Packed-key layout (invented here): x and z need to cover the world
    // border at +/-30,000,000 blocks = +/-1,875,000 sections, which fits in
    // 21 unsigned bits after biasing by 2^20 (range -1,048,576..+1,048,575 is
    // NOT enough, so use 22 bits: -2,097,152..+2,097,151 sections =
    // +/-33.5M blocks, safely past the border). y gets the remaining bits:
    // build height is -64..320 blocks = sections -4..20, so 10 biased bits
    // (-512..511 sections) is generous. 22 + 22 + 10 = 54 bits of the long.
    private static final int XZ_BITS = 22;
    private static final int Y_BITS = 10;
    private static final int XZ_BIAS = 1 << (XZ_BITS - 1);
    private static final int Y_BIAS = 1 << (Y_BITS - 1);
    private static final long XZ_MASK = (1L << XZ_BITS) - 1L;
    private static final long Y_MASK = (1L << Y_BITS) - 1L;

    /** Section containing a block position. Floor division via shift. */
    public static SectionAddress ofBlock(int blockX, int blockY, int blockZ) {
        return new SectionAddress(blockX >> 4, blockY >> 4, blockZ >> 4);
    }

    /** Block-space origin (minimum corner) of this section. */
    public int originBlockX() { return sx << 4; }
    public int originBlockY() { return sy << 4; }
    public int originBlockZ() { return sz << 4; }

    /** Centre of the section in block space, for distance tests. */
    public double centreBlockX() { return originBlockX() + SECTION_SIZE / 2.0; }
    public double centreBlockY() { return originBlockY() + SECTION_SIZE / 2.0; }
    public double centreBlockZ() { return originBlockZ() + SECTION_SIZE / 2.0; }

    /**
     * Neighbouring section one step along a face. Face numbering is defined
     * by {@code sight.PortalMask}: 0=-X, 1=+X, 2=-Y, 3=+Y, 4=-Z, 5=+Z.
     * Duplicated as plain arithmetic here so core does not depend on sight.
     */
    public SectionAddress neighbour(int face) {
        return switch (face) {
            case 0 -> new SectionAddress(sx - 1, sy, sz);
            case 1 -> new SectionAddress(sx + 1, sy, sz);
            case 2 -> new SectionAddress(sx, sy - 1, sz);
            case 3 -> new SectionAddress(sx, sy + 1, sz);
            case 4 -> new SectionAddress(sx, sy, sz - 1);
            case 5 -> new SectionAddress(sx, sy, sz + 1);
            default -> throw new IllegalArgumentException("face must be 0..5, got " + face);
        };
    }

    /** Squared distance in sections between two addresses (cheap ordering). */
    public int distanceSquaredTo(SectionAddress other) {
        int dx = sx - other.sx, dy = sy - other.sy, dz = sz - other.sz;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Single-long key for hash sets/maps. See layout note above. */
    public long packedKey() {
        long x = (sx + XZ_BIAS) & XZ_MASK;
        long z = (sz + XZ_BIAS) & XZ_MASK;
        long y = (sy + Y_BIAS) & Y_MASK;
        return (x << (XZ_BITS + Y_BITS)) | (z << Y_BITS) | y;
    }

    public static SectionAddress fromPackedKey(long key) {
        int y = (int) (key & Y_MASK) - Y_BIAS;
        int z = (int) ((key >>> Y_BITS) & XZ_MASK) - XZ_BIAS;
        int x = (int) ((key >>> (XZ_BITS + Y_BITS)) & XZ_MASK) - XZ_BIAS;
        return new SectionAddress(x, y, z);
    }
}
