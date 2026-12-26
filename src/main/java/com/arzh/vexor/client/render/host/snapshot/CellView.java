package com.arzh.vexor.client.render.host.snapshot;

import java.util.Objects;

/**
 * Immutable view of one cell (one block position) inside a section snapshot.
 *
 * <p>Everything a worker-thread mesher needs about a cell, with no Minecraft
 * types: the platform adapter resolves block states, light and biome colour
 * once, on the thread that owns the world, and freezes the result here.
 *
 * @param kind               rendering class of the cell
 * @param stateId            opaque platform id for the exact block state
 *                           (registry/state id chosen by the adapter; 0 is
 *                           the conventional air id). Meaning is defined by
 *                           the adapter that filled the snapshot, not here.
 * @param fluidHeightEighths fluid surface height in eighths of a block,
 *                           0..8; meaningful only for {@link CellKind#FLUID},
 *                           factories set 0 for every other kind
 * @param blockLight         block-emitted light level at this cell, 0..15
 * @param skyLight           sky light level at this cell, 0..15
 * @param tintArgb           biome tint for this cell as packed ARGB
 *                           ({@code 0xAARRGGBB}); {@code 0xFFFFFFFF} (white)
 *                           means "no tint". The adapter fills this from the
 *                           biome colour at the cell position (grass,
 *                           foliage and water colours), already blended
 *                           across biome borders if it wants smooth tinting;
 *                           the mesher just multiplies vertex colour by it.
 * @param fullCube           true when the cell's occlusion shape fills the
 *                           whole block cube; combined with
 *                           {@link CellKind#FULL_OPAQUE} this is what lets a
 *                           mesher cull the shared face of a neighbour
 */
public record CellView(CellKind kind, int stateId, int fluidHeightEighths,
                       int blockLight, int skyLight, int tintArgb,
                       boolean fullCube) {

    /** Packed ARGB white: the "no biome tint" value. */
    public static final int NO_TINT = 0xFFFFFFFF;

    /** Shared air cell with no light. Prefer {@link #air()} at call sites. */
    private static final CellView AIR = new CellView(
            CellKind.AIR, 0, 0, 0, 0, NO_TINT, false);

    public CellView {
        Objects.requireNonNull(kind, "kind");
        if (fluidHeightEighths < 0 || fluidHeightEighths > 8) {
            throw new IllegalArgumentException(
                    "fluidHeightEighths must be 0..8, got " + fluidHeightEighths);
        }
        if (blockLight < 0 || blockLight > 15) {
            throw new IllegalArgumentException(
                    "blockLight must be 0..15, got " + blockLight);
        }
        if (skyLight < 0 || skyLight > 15) {
            throw new IllegalArgumentException(
                    "skyLight must be 0..15, got " + skyLight);
        }
    }

    /** Air with no light. */
    public static CellView air() {
        return AIR;
    }

    /** Air carrying light levels (light lives in air cells too). */
    public static CellView air(int blockLight, int skyLight) {
        return new CellView(CellKind.AIR, 0, 0, blockLight, skyLight,
                NO_TINT, false);
    }

    /** Full opaque cube, no tint, no light. */
    public static CellView opaque(int stateId) {
        return opaque(stateId, 0, 0);
    }

    /** Full opaque cube with light levels, no tint. */
    public static CellView opaque(int stateId, int blockLight, int skyLight) {
        return new CellView(CellKind.FULL_OPAQUE, stateId, 0,
                blockLight, skyLight, NO_TINT, true);
    }

    /** Alpha-tested cell; {@code fullCube} is false unless set explicitly. */
    public static CellView cutout(int stateId, int tintArgb,
                                  int blockLight, int skyLight) {
        return new CellView(CellKind.CUTOUT, stateId, 0,
                blockLight, skyLight, tintArgb, false);
    }

    /** Alpha-blended cell. */
    public static CellView translucent(int stateId, int tintArgb,
                                       int blockLight, int skyLight) {
        return new CellView(CellKind.TRANSLUCENT, stateId, 0,
                blockLight, skyLight, tintArgb, false);
    }

    /** Fluid cell with no light. Height is in eighths of a block, 0..8. */
    public static CellView fluid(int stateId, int heightEighths, int tintArgb) {
        return fluid(stateId, heightEighths, tintArgb, 0, 0);
    }

    /** Fluid cell with light levels. Height is in eighths, 0..8. */
    public static CellView fluid(int stateId, int heightEighths, int tintArgb,
                                 int blockLight, int skyLight) {
        return new CellView(CellKind.FLUID, stateId, heightEighths,
                blockLight, skyLight, tintArgb, false);
    }

    public boolean isAir() {
        return kind == CellKind.AIR;
    }

    /**
     * True when this cell completely hides the shared face of an adjacent
     * cell, so the mesher may cull that face.
     */
    public boolean hidesNeighbourFace() {
        return kind == CellKind.FULL_OPAQUE && fullCube;
    }

    /** Copy with different light levels; everything else unchanged. */
    public CellView withLight(int newBlockLight, int newSkyLight) {
        return new CellView(kind, stateId, fluidHeightEighths,
                newBlockLight, newSkyLight, tintArgb, fullCube);
    }

    /** Copy with a different biome tint; everything else unchanged. */
    public CellView withTint(int newTintArgb) {
        return new CellView(kind, stateId, fluidHeightEighths,
                blockLight, skyLight, newTintArgb, fullCube);
    }
}
