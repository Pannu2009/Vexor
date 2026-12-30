package com.arzh.vexor.chronicx.meshing;

/**
 * An immutable snapshot of one 16x16x16 voxel section, plus the one-voxel
 * shell of neighbours around it.
 *
 * <p>The shell matters for face culling at the section border: whether a
 * face on the edge of the section is visible depends on the voxel just
 * outside the section, which belongs to a neighbouring section. A snapshot
 * therefore answers queries from {@link #MIN} to {@link #MAX} inclusive on
 * every axis. Coordinates 0..15 are the section itself; -1 and 16 are the
 * neighbouring shell. A caller that does not know the neighbouring section
 * should report {@link VoxelType#AIR} there, which keeps border faces
 * visible (the safe choice: an extra face is cheaper than a hole).
 *
 * <p>Implementations must be safe to read from a meshing thread while the
 * live world keeps changing; that is the point of taking a snapshot.
 */
public interface VoxelSectionSnapshot {

    /** Edge length of the section in voxels. */
    int SIZE = 16;

    /** Lowest queryable coordinate on any axis (the neighbour shell). */
    int MIN = -1;

    /** Highest queryable coordinate on any axis (the neighbour shell). */
    int MAX = SIZE;

    /**
     * The voxel at the given coordinates. Each coordinate must be within
     * [{@link #MIN}, {@link #MAX}]; implementations may throw
     * {@link IllegalArgumentException} outside that range and must never
     * return {@code null}.
     */
    VoxelType voxelAt(int x, int y, int z);
}
