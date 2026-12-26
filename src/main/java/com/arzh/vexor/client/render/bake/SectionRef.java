package com.arzh.vexor.client.render.bake;

/**
 * Identity of one 16x16x16 chunk section, in section coordinates
 * (block coordinate divided by 16). Bake-local value type so this module
 * needs no Minecraft or core types.
 */
public record SectionRef(int x, int y, int z) {

    /** Section containing the given block position. */
    public static SectionRef containingBlock(int blockX, int blockY, int blockZ) {
        return new SectionRef(Math.floorDiv(blockX, 16),
                Math.floorDiv(blockY, 16), Math.floorDiv(blockZ, 16));
    }

    public SectionRef offset(int dx, int dy, int dz) {
        return new SectionRef(x + dx, y + dy, z + dz);
    }

    /** Squared distance between section centres; ordering-identical to distance. */
    public long distanceSquaredTo(SectionRef other) {
        long dx = x - other.x;
        long dy = y - other.y;
        long dz = z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
