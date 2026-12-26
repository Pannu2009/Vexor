package com.arzh.vexor.client.render.host.snapshot;

/**
 * Coarse rendering class of one cell in a section snapshot.
 *
 * <p>This is deliberately coarser than a block state: it carries only what a
 * mesher needs to decide face culling and which draw pass geometry belongs
 * to. The exact appearance still comes from {@link CellView#stateId()},
 * which the platform adapter maps back to a real block state / model.
 */
public enum CellKind {

    /** Empty cell: no geometry, never occludes a neighbour face. */
    AIR,

    /**
     * Fully opaque cell. When {@link CellView#fullCube()} is also true, the
     * shared face of an adjacent cell is hidden and can be culled.
     */
    FULL_OPAQUE,

    /**
     * Alpha-tested cell (leaves, plants, grates): fragments below the alpha
     * threshold are discarded, so it never hides a neighbour face outright.
     */
    CUTOUT,

    /**
     * Alpha-blended cell (glass, ice): drawn in the sorted translucent pass,
     * never hides a neighbour face outright.
     */
    TRANSLUCENT,

    /**
     * Fluid cell. Surface height is {@link CellView#fluidHeightEighths()};
     * faces against the same fluid are culled by the mesher, faces against
     * air or a different fluid are emitted.
     */
    FLUID
}
