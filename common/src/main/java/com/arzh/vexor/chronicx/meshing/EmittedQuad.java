/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.2-4.5.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * One meshed quad ready for vertex packing: section-local positions, sprite
 * UVs, per-vertex colour (tint x directional shade x AO, alpha from tint),
 * and per-vertex block/sky light kept separate so the shader lightmap can
 * apply time-of-day without re-meshing.
 *
 * <p>Immutable. {@link #indices()} gives the two triangles, honouring the
 * AO diagonal flip chosen during lighting.
 */
public final class EmittedQuad {

    private final int cellX;
    private final int cellY;
    private final int cellZ;
    private final ModelLayer layer;
    private final int spriteId;
    private final Direction facing; // nullable for unculled model quads
    private final boolean doubleSided;
    private final boolean flipDiagonal;
    private final float[] positions;  // 4*3 section-local
    private final float[] uvs;        // 4*2 sprite-local
    private final float[] colours;    // 4*4 RGBA 0..1
    private final float[] blockLight; // 4, 0..15
    private final float[] skyLight;   // 4, 0..15

    EmittedQuad(int cellX, int cellY, int cellZ, ModelLayer layer, int spriteId,
                Direction facing, boolean doubleSided, boolean flipDiagonal,
                float[] positions, float[] uvs, float[] colours,
                float[] blockLight, float[] skyLight) {
        this.cellX = cellX;
        this.cellY = cellY;
        this.cellZ = cellZ;
        this.layer = Objects.requireNonNull(layer, "layer");
        this.spriteId = spriteId;
        this.facing = facing;
        this.doubleSided = doubleSided;
        this.flipDiagonal = flipDiagonal;
        this.positions = checked(positions, 12, "positions");
        this.uvs = checked(uvs, 8, "uvs");
        this.colours = checked(colours, 16, "colours");
        this.blockLight = checked(blockLight, 4, "blockLight");
        this.skyLight = checked(skyLight, 4, "skyLight");
    }

    private static float[] checked(float[] values, int length, String name) {
        Objects.requireNonNull(values, name);
        if (values.length != length) {
            throw new IllegalArgumentException(name + " must hold " + length + " floats");
        }
        for (float f : values) {
            if (!Float.isFinite(f)) {
                throw new IllegalArgumentException("non-finite value in " + name);
            }
        }
        return values.clone();
    }

    public int cellX() {
        return cellX;
    }

    public int cellY() {
        return cellY;
    }

    public int cellZ() {
        return cellZ;
    }

    public ModelLayer layer() {
        return layer;
    }

    public int spriteId() {
        return spriteId;
    }

    public Direction facing() {
        return facing;
    }

    /** Fluids and cross plants must show from both sides. */
    public boolean doubleSided() {
        return doubleSided;
    }

    public boolean flipDiagonal() {
        return flipDiagonal;
    }

    public float position(int vertex, int axis) {
        return positions[vertex * 3 + axis];
    }

    public float u(int vertex) {
        return uvs[vertex * 2];
    }

    public float v(int vertex) {
        return uvs[vertex * 2 + 1];
    }

    /** Colour channel 0..3 (RGBA) of one vertex, 0..1. */
    public float colour(int vertex, int channel) {
        return colours[vertex * 4 + channel];
    }

    public float blockLight(int vertex) {
        return blockLight[vertex];
    }

    public float skyLight(int vertex) {
        return skyLight[vertex];
    }

    public float[] positions() {
        return positions.clone();
    }

    /** Two triangles as vertex indices 0..3, AO flip applied. */
    public int[] indices() {
        if (flipDiagonal) {
            return new int[] {1, 2, 3, 1, 3, 0};
        }
        return new int[] {0, 1, 2, 0, 2, 3};
    }

    /** Mean of the four corners; used by translucent sorting. */
    public float[] centroid() {
        float[] c = new float[3];
        for (int i = 0; i < 4; i++) {
            for (int axis = 0; axis < 3; axis++) {
                c[axis] += positions[i * 3 + axis] / 4f;
            }
        }
        return c;
    }

    @Override
    public String toString() {
        return "EmittedQuad[" + layer + " sprite=" + spriteId + " facing=" + facing
                + " cell=" + cellX + "," + cellY + "," + cellZ + "]";
    }
}
