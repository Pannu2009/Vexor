package com.arzh.vexor.chronicx.meshing;

import java.util.Arrays;
import java.util.Objects;

/**
 * A {@link VoxelSectionSnapshot} backed by a flat array covering the section
 * and its one-voxel neighbour shell: 18x18x18 entries.
 *
 * <p>Instances are immutable. Use {@link Builder} to fill one in; anything
 * never set defaults to {@link VoxelType#AIR}, including the whole shell.
 */
public final class ArrayVoxelSectionSnapshot implements VoxelSectionSnapshot {

    /** Edge length including the shell: coordinates -1..16. */
    private static final int EXTENT = SIZE + 2;

    private final VoxelType[] voxels;

    private ArrayVoxelSectionSnapshot(VoxelType[] voxels) {
        this.voxels = voxels;
    }

    private static int index(int x, int y, int z) {
        // Shift shell coordinates (-1..16) into array coordinates (0..17).
        return ((y + 1) * EXTENT + (z + 1)) * EXTENT + (x + 1);
    }

    private static void checkRange(int x, int y, int z) {
        if (x < MIN || x > MAX || y < MIN || y > MAX || z < MIN || z > MAX) {
            throw new IllegalArgumentException(
                    "coordinate out of range [" + MIN + ".." + MAX + "]: "
                            + x + "," + y + "," + z);
        }
    }

    @Override
    public VoxelType voxelAt(int x, int y, int z) {
        checkRange(x, y, z);
        return voxels[index(x, y, z)];
    }

    /** A snapshot with nothing in it, shell included. */
    public static ArrayVoxelSectionSnapshot empty() {
        return new Builder().build();
    }

    /** Mutable filler for an immutable snapshot. Not thread-safe. */
    public static final class Builder {

        private final VoxelType[] voxels = new VoxelType[EXTENT * EXTENT * EXTENT];

        public Builder() {
            Arrays.fill(voxels, VoxelType.AIR);
        }

        /** Set one voxel; shell coordinates (-1 or 16) are allowed. */
        public Builder set(int x, int y, int z, VoxelType type) {
            checkRange(x, y, z);
            voxels[index(x, y, z)] = Objects.requireNonNull(type, "type");
            return this;
        }

        /** Fill the section itself (0..15 on every axis), leaving the shell as-is. */
        public Builder fillSection(VoxelType type) {
            Objects.requireNonNull(type, "type");
            for (int y = 0; y < SIZE; y++) {
                for (int z = 0; z < SIZE; z++) {
                    for (int x = 0; x < SIZE; x++) {
                        voxels[index(x, y, z)] = type;
                    }
                }
            }
            return this;
        }

        /** An immutable snapshot; later builder edits do not affect it. */
        public ArrayVoxelSectionSnapshot build() {
            return new ArrayVoxelSectionSnapshot(voxels.clone());
        }
    }
}
