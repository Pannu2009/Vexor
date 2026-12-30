package com.arzh.vexor.chronicx.meshing;

/**
 * The only voxel classification the meshing core needs.
 *
 * <p>This is deliberately not a block registry: a caller maps its own
 * block states onto these three kinds when it builds a snapshot, and the
 * mesher never learns anything else about the game.
 */
public enum VoxelType {
    /** Empty space. Emits no faces and occludes nothing. */
    AIR,

    /** A full cube that fully occludes the face touching it. */
    OPAQUE,

    /**
     * A full cube rendered in the translucent pass (glass-like / water-like).
     * It does not occlude an opaque neighbour's face, and faces between two
     * translucent cubes are culled so the shared plane is not blended twice.
     */
    TRANSLUCENT;

    public boolean isAir() {
        return this == AIR;
    }

    /** True when this voxel completely hides a face pressed against it. */
    public boolean fullyOccludes() {
        return this == OPAQUE;
    }
}
