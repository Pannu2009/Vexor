/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.4.
 * Written from the ChronicX behaviour spec and general voxel-lighting
 * knowledge (per-vertex light averaging and the classic side/side/corner
 * ambient-occlusion rule). No third-party renderer source was consulted. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * Per-vertex lighting for one axis-aligned face of the cell at (x, y, z)
 * facing {@code direction}: block/sky light, ambient-occlusion factor and
 * directional shade, plus whether the quad diagonal should flip.
 *
 * <p><b>Flat mode</b> (smooth lighting off): every vertex takes the light of
 * the cell in front of the face, AO factor 1.
 *
 * <p><b>Smooth mode:</b> each vertex averages the light of the four cells
 * around it in the plane in front of the face (the face cell, the two edge
 * neighbours and the corner neighbour). A sample cell that fully occludes
 * contributes the face cell's light instead of its own, so light does not
 * leak or get swallowed through a solid corner. AO per vertex follows the
 * standard voxel rule from the same three neighbours: if both edge
 * neighbours occlude, the corner is fully occluded (level 0); otherwise
 * level = 3 - (edge1 + edge2 + corner occluders). Levels map to factors
 * 0.45 / 0.633 / 0.817 / 1.0.
 *
 * <p><b>Diagonal flip:</b> when the (0,2) diagonal joins a darker pair than
 * the (1,3) diagonal, triangulating along (0,2) would streak the dark
 * corner across the face, so the mesher flips to (1,3). {@link Result}
 * reports this; {@link EmittedQuad#indices()} honours it.
 *
 * <p><b>Directional shade</b> (observable vanilla-style factors): up 1.0,
 * down 0.5, north/south 0.8, east/west 0.6. Quads that opt out of shading,
 * and emissive quads, are not darkened; emissive quads are full-bright
 * (block 15, sky 15, AO 1, shade 1) regardless of surroundings.
 *
 * <p>Vertex order matches {@link Direction#corner(int, int, int, int)}.
 * Stateless and thread-safe.
 */
public final class FaceLighting {

    /** AO factor for a fully occluded corner (level 0); level 3 is 1.0. */
    public static final float AO_MIN = 0.45f;

    private FaceLighting() {
    }

    public static float directionalShade(Direction direction) {
        switch (Objects.requireNonNull(direction, "direction")) {
            case POS_Y:
                return 1.0f;
            case NEG_Y:
                return 0.5f;
            case NEG_Z:
            case POS_Z:
                return 0.8f;
            case NEG_X:
            case POS_X:
                return 0.6f;
            default:
                throw new IllegalStateException("unreachable");
        }
    }

    /** AO factor for a level 0..3. */
    public static float aoFactor(int level) {
        if (level < 0 || level > 3) {
            throw new IllegalArgumentException("ao level out of range 0..3: " + level);
        }
        return AO_MIN + (1.0f - AO_MIN) * (level / 3.0f);
    }

    public static Result light(Direction direction, int x, int y, int z,
                               CellView view, boolean smooth,
                               boolean shadeEnabled, boolean emissive) {
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(view, "view");
        float[] block = new float[4];
        float[] sky = new float[4];
        float[] ao = new float[4];

        if (emissive) {
            for (int i = 0; i < 4; i++) {
                block[i] = 15f;
                sky[i] = 15f;
                ao[i] = 1f;
            }
            return new Result(block, sky, ao, 1f, false);
        }

        float shade = shadeEnabled ? directionalShade(direction) : 1f;
        int nx = x + direction.dx();
        int ny = y + direction.dy();
        int nz = z + direction.dz();
        LightSample face = requireLight(view, nx, ny, nz);

        if (!smooth) {
            for (int i = 0; i < 4; i++) {
                block[i] = face.block();
                sky[i] = face.sky();
                ao[i] = 1f;
            }
            return new Result(block, sky, ao, shade, false);
        }

        // Tangent axes: the two axes perpendicular to the face normal.
        int axis = direction.dx() != 0 ? 0 : (direction.dy() != 0 ? 1 : 2);
        int tangentA = (axis + 1) % 3;
        int tangentB = (axis + 2) % 3;

        for (int i = 0; i < 4; i++) {
            int[] corner = direction.corner(0, 0, 0, i);
            int signA = corner[tangentA] == 1 ? 1 : -1;
            int signB = corner[tangentB] == 1 ? 1 : -1;
            int[] side1 = offset(nx, ny, nz, tangentA, signA);
            int[] side2 = offset(nx, ny, nz, tangentB, signB);
            int[] cornerCell = offset(side1[0], side1[1], side1[2], tangentB, signB);

            boolean occ1 = view.occludes(side1[0], side1[1], side1[2]);
            boolean occ2 = view.occludes(side2[0], side2[1], side2[2]);
            boolean occC = view.occludes(cornerCell[0], cornerCell[1], cornerCell[2]);

            int level = (occ1 && occ2)
                    ? 0
                    : 3 - ((occ1 ? 1 : 0) + (occ2 ? 1 : 0) + (occC ? 1 : 0));
            ao[i] = aoFactor(level);

            float blockSum = face.block();
            float skySum = face.sky();
            LightSample s1 = occ1 ? face : requireLight(view, side1[0], side1[1], side1[2]);
            LightSample s2 = occ2 ? face : requireLight(view, side2[0], side2[1], side2[2]);
            LightSample sc = occC ? face
                    : requireLight(view, cornerCell[0], cornerCell[1], cornerCell[2]);
            blockSum += s1.block() + s2.block() + sc.block();
            skySum += s1.sky() + s2.sky() + sc.sky();
            block[i] = blockSum / 4f;
            sky[i] = skySum / 4f;
        }

        boolean flip = (ao[0] + ao[2]) < (ao[1] + ao[3]);
        return new Result(block, sky, ao, shade, flip);
    }

    private static int[] offset(int x, int y, int z, int axis, int delta) {
        int[] p = {x, y, z};
        p[axis] += delta;
        return p;
    }

    private static LightSample requireLight(CellView view, int x, int y, int z) {
        LightSample light = view.lightAt(x, y, z);
        if (light == null) {
            throw new IllegalStateException(
                    "cell view returned null light at " + x + "," + y + "," + z);
        }
        return light;
    }

    /** Lighting for four vertices, in {@link Direction} corner order. */
    public static final class Result {
        private final float[] blockLight;
        private final float[] skyLight;
        private final float[] aoFactor;
        private final float shade;
        private final boolean flipDiagonal;

        Result(float[] blockLight, float[] skyLight, float[] aoFactor,
               float shade, boolean flipDiagonal) {
            this.blockLight = blockLight;
            this.skyLight = skyLight;
            this.aoFactor = aoFactor;
            this.shade = shade;
            this.flipDiagonal = flipDiagonal;
        }

        /** Per-vertex block light, 0..15 (fractional when smoothed). */
        public float blockLight(int vertex) {
            return blockLight[vertex];
        }

        /** Per-vertex sky light, 0..15 (fractional when smoothed). */
        public float skyLight(int vertex) {
            return skyLight[vertex];
        }

        /** Per-vertex AO multiplier, {@link FaceLighting#AO_MIN}..1. */
        public float aoFactor(int vertex) {
            return aoFactor[vertex];
        }

        /** Directional shade multiplier for the whole face. */
        public float shade() {
            return shade;
        }

        /** True when triangulation should use the (1,3) diagonal. */
        public boolean flipDiagonal() {
            return flipDiagonal;
        }
    }
}
