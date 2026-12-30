package com.arzh.vexor.chronicx.host.core;

/**
 * Integer section coordinates (spec section 2). A section is 16x16x16 blocks;
 * block coordinates convert with floor division so negative positions work.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 2, 3.
 * Clean-room: spec + general knowledge only.
 */
public record SectionKey(int x, int y, int z) implements Comparable<SectionKey> {

    public static final int SIZE = 16;

    public static SectionKey ofBlock(int blockX, int blockY, int blockZ) {
        return new SectionKey(
                Math.floorDiv(blockX, SIZE),
                Math.floorDiv(blockY, SIZE),
                Math.floorDiv(blockZ, SIZE));
    }

    /** Smallest block coordinate inside this section, per axis. */
    public int originBlockX() { return x * SIZE; }
    public int originBlockY() { return y * SIZE; }
    public int originBlockZ() { return z * SIZE; }

    public SectionKey offset(int dx, int dy, int dz) {
        return new SectionKey(x + dx, y + dy, z + dz);
    }

    public int chebyshevDistanceTo(SectionKey other) {
        return Math.max(Math.abs(x - other.x),
                Math.max(Math.abs(y - other.y), Math.abs(z - other.z)));
    }

    /** Squared distance from a world-space point to this section's centre. */
    public double distanceSquaredToCentre(double px, double py, double pz) {
        double dx = originBlockX() + SIZE / 2.0 - px;
        double dy = originBlockY() + SIZE / 2.0 - py;
        double dz = originBlockZ() + SIZE / 2.0 - pz;
        return dx * dx + dy * dy + dz * dz;
    }

    @Override
    public int compareTo(SectionKey other) {
        int c = Integer.compare(x, other.x);
        if (c != 0) return c;
        c = Integer.compare(y, other.y);
        if (c != 0) return c;
        return Integer.compare(z, other.z);
    }
}
