/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.3-4.5.
 * Written from the ChronicX behaviour spec and general voxel-fluid
 * knowledge. No third-party renderer source was consulted. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * Meshes fluid cells (water-like, lava-like, modded kinds) into surface,
 * side and bottom quads.
 *
 * <p>Heights: a cell's surface height is 0.875 for a full/source cell
 * (amount 8) and {@code amount / 9} below that, so a lone source sits
 * visibly below the block top. If the same fluid is directly above, the
 * surface is internal: no top face, and side faces run the full height.
 * Each top corner's height averages the surface heights of the same-kind
 * fluid cells touching that corner, which lowers edges next to air and
 * slopes the surface toward thinner neighbours; a corner touching a cell
 * with same-kind fluid above it is full height. Occluding neighbours do
 * not drag a corner down.
 *
 * <p>Face rules: a face against same-kind fluid is internal and culled; a
 * face against a fully occluding cell is culled; every other face
 * (air, a different fluid, a non-occluding block) is emitted. Side quads
 * span from the cell floor to the corner heights even against a lower
 * different fluid — a documented simplification; the overlap is inside
 * the other fluid and not visible from outside it. All fluid quads are
 * double-sided so the surface shows from underwater/below.
 *
 * <p>Flow: a flowing cell uses its flow sprite on top with UVs rotated by
 * the flow direction (scaled so rotated UVs stay inside the sprite);
 * a still cell uses its still sprite unrotated. Lighting follows the face
 * direction through {@link FaceLighting}; emissive fluids (lava-like) are
 * full-bright. Stateless and thread-safe.
 */
public final class FluidMesher {

    /** Surface height of a full/source cell with no fluid above it. */
    public static final float SOURCE_HEIGHT = 0.875f;

    private static final Direction[] SIDES = {
            Direction.NEG_X, Direction.POS_X, Direction.NEG_Z, Direction.POS_Z};

    public LayeredMeshResult mesh(CellView view, TintSource tints, boolean smoothLighting) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(tints, "tints");
        LayeredMeshResult.Collector out = new LayeredMeshResult.Collector();
        for (int y = 0; y < CellView.SIZE; y++) {
            for (int z = 0; z < CellView.SIZE; z++) {
                for (int x = 0; x < CellView.SIZE; x++) {
                    FluidState fluid = view.fluidAt(x, y, z);
                    if (fluid != null) {
                        meshCell(view, tints, smoothLighting, x, y, z, fluid, out);
                    }
                }
            }
        }
        return out.build();
    }

    /** Surface height of one cell, ignoring neighbours. */
    public static float surfaceHeight(FluidState fluid) {
        Objects.requireNonNull(fluid, "fluid");
        return fluid.amount() >= 8 ? SOURCE_HEIGHT : fluid.amount() / 9f;
    }

    /**
     * Height of the surface corner at ({@code cornerX}, {@code cornerZ})
     * of cell (x, y, z), each corner coordinate 0 or 1: the average over
     * same-kind fluid cells touching that corner, or 1 when any of them
     * has same-kind fluid above.
     */
    public static float cornerHeight(CellView view, int x, int y, int z,
                                     int cornerX, int cornerZ) {
        FluidState self = view.fluidAt(x, y, z);
        if (self == null) {
            throw new IllegalArgumentException("no fluid at " + x + "," + y + "," + z);
        }
        if (sameKind(view.fluidAt(x, y + 1, z), self)) {
            return 1f;
        }
        float sum = 0f;
        int count = 0;
        for (int dz = cornerZ - 1; dz <= cornerZ; dz++) {
            for (int dx = cornerX - 1; dx <= cornerX; dx++) {
                int cx = x + dx;
                int cz = z + dz;
                if (cx < CellView.MIN || cx > CellView.MAX
                        || cz < CellView.MIN || cz > CellView.MAX) {
                    continue;
                }
                FluidState neighbour = view.fluidAt(cx, y, cz);
                if (!sameKind(neighbour, self)) {
                    continue;
                }
                if (sameKind(view.fluidAt(cx, y + 1, cz), self)) {
                    return 1f;
                }
                sum += surfaceHeight(neighbour);
                count++;
            }
        }
        // The cell itself always touches its own corners, so count >= 1.
        return sum / count;
    }

    private static boolean sameKind(FluidState a, FluidState b) {
        return a != null && b != null && a.kindId() == b.kindId();
    }

    private void meshCell(CellView view, TintSource tints, boolean smooth,
                          int x, int y, int z, FluidState fluid,
                          LayeredMeshResult.Collector out) {
        int tint = QuadEmitter.tintFor(tints, x, y, z, fluid.tintIndex());

        // Top surface.
        FluidState above = view.fluidAt(x, y + 1, z);
        if (!sameKind(above, fluid) && !view.occludes(x, y + 1, z)) {
            float[] positions = new float[12];
            float[] uvs = new float[8];
            for (int i = 0; i < 4; i++) {
                int[] c = Direction.POS_Y.corner(0, 0, 0, i);
                positions[i * 3] = x + c[0];
                positions[i * 3 + 1] = y + cornerHeight(view, x, y, z, c[0], c[2]);
                positions[i * 3 + 2] = z + c[2];
                uvs[i * 2] = c[0];
                uvs[i * 2 + 1] = c[2];
            }
            int sprite = fluid.stillSpriteId();
            if (fluid.isFlowing()) {
                sprite = fluid.flowSpriteId();
                rotateUvs(uvs, fluid.flowX(), fluid.flowZ());
            }
            emit(view, smooth, x, y, z, fluid, Direction.POS_Y, sprite,
                    positions, uvs, tint, out);
        }

        // Bottom.
        FluidState below = view.fluidAt(x, y - 1, z);
        if (!sameKind(below, fluid) && !view.occludes(x, y - 1, z)) {
            float[] positions = new float[12];
            float[] uvs = new float[8];
            for (int i = 0; i < 4; i++) {
                int[] c = Direction.NEG_Y.corner(0, 0, 0, i);
                positions[i * 3] = x + c[0];
                positions[i * 3 + 1] = y;
                positions[i * 3 + 2] = z + c[2];
                uvs[i * 2] = c[0];
                uvs[i * 2 + 1] = c[2];
            }
            emit(view, smooth, x, y, z, fluid, Direction.NEG_Y,
                    fluid.stillSpriteId(), positions, uvs, tint, out);
        }

        // Sides.
        for (Direction side : SIDES) {
            int nx = x + side.dx();
            int nz = z + side.dz();
            if (sameKind(view.fluidAt(nx, y, nz), fluid) || view.occludes(nx, y, nz)) {
                continue;
            }
            float[] positions = new float[12];
            float[] uvs = new float[8];
            for (int i = 0; i < 4; i++) {
                int[] c = side.corner(0, 0, 0, i);
                float top = cornerHeight(view, x, y, z, c[0], c[2]);
                float height = c[1] == 1 ? top : 0f;
                positions[i * 3] = x + c[0];
                positions[i * 3 + 1] = y + height;
                positions[i * 3 + 2] = z + c[2];
                uvs[i * 2] = side.dx() != 0 ? c[2] : c[0];
                uvs[i * 2 + 1] = 1f - height;
            }
            int sprite = fluid.isFlowing() || fluid.falling()
                    ? fluid.flowSpriteId() : fluid.stillSpriteId();
            emit(view, smooth, x, y, z, fluid, side, sprite,
                    positions, uvs, tint, out);
        }
    }

    private void emit(CellView view, boolean smooth, int x, int y, int z,
                      FluidState fluid, Direction facing, int sprite,
                      float[] positions, float[] uvs, int tint,
                      LayeredMeshResult.Collector out) {
        FaceLighting.Result lighting = FaceLighting.light(
                facing, x, y, z, view, smooth, true, fluid.emissive());
        out.add(QuadEmitter.emit(x, y, z, fluid.layer(), sprite, facing,
                true, positions, uvs, lighting, tint));
    }

    /**
     * Rotate sprite UVs around the centre by the flow direction, scaled by
     * {@code 1/(|cos|+|sin|)} so the rotated square stays inside the
     * sprite instead of bleeding into neighbouring atlas sprites.
     */
    static void rotateUvs(float[] uvs, float flowX, float flowZ) {
        double angle = Math.atan2(flowZ, flowX);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double scale = 1.0 / (Math.abs(cos) + Math.abs(sin));
        for (int i = 0; i < 4; i++) {
            double du = (uvs[i * 2] - 0.5) * scale;
            double dv = (uvs[i * 2 + 1] - 0.5) * scale;
            // Clamp against float error at the sprite edge.
            uvs[i * 2] = clamp01(0.5 + du * cos - dv * sin);
            uvs[i * 2 + 1] = clamp01(0.5 + du * sin + dv * cos);
        }
    }

    private static float clamp01(double value) {
        return (float) Math.max(0.0, Math.min(1.0, value));
    }
}
