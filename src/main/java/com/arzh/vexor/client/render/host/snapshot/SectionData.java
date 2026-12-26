package com.arzh.vexor.client.render.host.snapshot;

import com.arzh.vexor.client.render.core.SectionAddress;

/**
 * Immutable snapshot of one 16x16x16 section plus a one-cell border ring,
 * taken so a mesher can run on a worker thread without touching the world.
 *
 * <h2>Coordinates</h2>
 * Section-local block coordinates. The section interior is {@code 0..15} on
 * each axis. The border ring at {@code -1} and {@code 16} on each axis
 * (faces, edges and corners: an 18x18x18 volume in total) holds the
 * neighbouring cells a mesher needs for face culling, ambient occlusion and
 * light sampling at the section boundary, so it never has to look into
 * another section.
 *
 * <p>Coordinates outside {@code -1..16} are a programming error:
 * {@link #cell(int, int, int)} throws {@link IndexOutOfBoundsException}
 * rather than silently returning air, because a mesher asking beyond the
 * border ring has a bug that air would hide as a rendering artefact. Callers
 * that genuinely want lenient sampling use {@link #cellOrAir(int, int, int)}.
 *
 * <h2>How the Minecraft adapter fills this</h2>
 * The platform (host) adapter, running on the thread that owns the client
 * world, walks world positions from {@code origin - 1} to
 * {@code origin + 16} on each axis (origin from {@link SectionAddress}) and
 * freezes one {@link CellView} per position:
 * <ul>
 *   <li>{@code stateId} — the block state's registry/state id;</li>
 *   <li>{@code kind} — classified from the state's render layer, occlusion
 *       and fluid state (empty &rarr; AIR, fluid &rarr; FLUID, translucent
 *       layer &rarr; TRANSLUCENT, cutout layer &rarr; CUTOUT, otherwise
 *       FULL_OPAQUE);</li>
 *   <li>{@code fluidHeightEighths} — fluid amount/level scaled to 0..8;</li>
 *   <li>{@code blockLight} / {@code skyLight} — light-engine levels at the
 *       position (air cells carry light too);</li>
 *   <li>{@code tintArgb} — biome colour for the position (grass, foliage or
 *       water tint as applicable, white when the block takes no tint),
 *       blended across biome borders by the adapter if smooth tinting is
 *       wanted, since the snapshot keeps exactly one tint per cell;</li>
 *   <li>{@code fullCube} — whether the state's occlusion shape is a full
 *       cube.</li>
 * </ul>
 * Border cells come from the neighbouring sections the same way. A border
 * position in an unloaded neighbour is filled as air (the adapter decides
 * its light; plain {@link CellView#air()} unless it knows better).
 *
 * <p>Implementations are immutable and safe to read from any thread.
 * {@link #cancelled()} is the one live signal: it may flip to true after
 * the snapshot is taken when the owning bake job is cancelled.
 */
public interface SectionData {

    /** Blocks per section edge; the interior is {@code 0..SIZE-1}. */
    int SIZE = 16;

    /** Lowest valid coordinate on each axis (the border ring). */
    int MIN = -1;

    /** Highest valid coordinate on each axis (the border ring). */
    int MAX = SIZE;

    /** Cells per axis including both border rings: 18. */
    int SPAN = SIZE + 2;

    /** Address of the section this snapshot was taken from. */
    SectionAddress address();

    /**
     * Cell at section-local coordinates, each in {@code -1..16}
     * ({@code 0..15} interior, {@code -1}/{@code 16} border ring).
     *
     * @throws IndexOutOfBoundsException if any coordinate is outside
     *                                   {@code -1..16}
     */
    CellView cell(int x, int y, int z);

    /**
     * True once the bake job that requested this snapshot has been
     * cancelled. Long-running meshers should poll this and bail out early.
     * The cell data itself never changes; only this signal is live.
     */
    boolean cancelled();

    /** True when all three coordinates are inside {@code -1..16}. */
    static boolean inRange(int x, int y, int z) {
        return x >= MIN && x <= MAX
                && y >= MIN && y <= MAX
                && z >= MIN && z <= MAX;
    }

    /**
     * Lenient sampling: like {@link #cell(int, int, int)} inside the
     * snapshot volume, plain air outside it.
     */
    default CellView cellOrAir(int x, int y, int z) {
        return inRange(x, y, z) ? cell(x, y, z) : CellView.air();
    }
}
