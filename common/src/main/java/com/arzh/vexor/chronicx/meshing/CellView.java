/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 3.4, 4.1.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

/**
 * Immutable snapshot of everything model/fluid meshing and lighting need
 * for one 16x16x16 section plus its one-cell neighbour shell, so border
 * culling, AO sampling and fluid edges can look across the section edge.
 * Coordinates run {@link #MIN}..{@link #MAX} on every axis; 0..15 is the
 * section itself.
 *
 * <p>Missing neighbour data must use safe fallbacks, never holes: no model,
 * not occluding, {@link LightSample#DAYLIGHT}, no fluid. The host re-meshes
 * the section when the neighbour arrives.
 *
 * <p>Implementations must be safe to read from a meshing worker thread
 * while the live world changes; that is the point of the snapshot.
 */
public interface CellView {

    int SIZE = VoxelSectionSnapshot.SIZE;
    int MIN = VoxelSectionSnapshot.MIN;
    int MAX = VoxelSectionSnapshot.MAX;

    /** Baked model at the cell, or null for no terrain geometry. */
    BakedModel modelAt(int x, int y, int z);

    /** True when the cell is a full opaque cube hiding faces touching it. */
    boolean occludes(int x, int y, int z);

    /** Light at the cell; never null. */
    LightSample lightAt(int x, int y, int z);

    /** Fluid in the cell, or null for none. */
    FluidState fluidAt(int x, int y, int z);
}
