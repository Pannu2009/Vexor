package com.arzh.vexor.client.render.host.fluid;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.host.mesher.PaintedQuad;
import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.model.SurfacePaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Builds surface quads for the FLUID cells of one section snapshot.
 *
 * <p>Own design choices (documented because the snapshot contract only
 * supplies {@code fluidHeightEighths}):
 *
 * <ul>
 *   <li><b>Surface height.</b> {@code height = eighths / 8} for eighths
 *       1..7. A full cell (8 eighths) whose top is exposed sits at
 *       {@value #FULL_SURFACE_HEIGHT} instead of 1.0, so the surface never
 *       z-fights the underside of a block placed on top of it and still
 *       reads as "full". Eighths are clamped to 1..8; a FLUID cell reporting
 *       0 is treated as the shallowest step rather than vanishing.</li>
 *   <li><b>Submerged cells.</b> If the cell above is also fluid, this cell
 *       is a full column: no top face, and its side faces run the full
 *       1.0 height so they meet the surface cell above with no gap.</li>
 *   <li><b>Corner slope.</b> Each top corner height is the average of the
 *       surface heights of the fluid cells sharing that corner column (the
 *       2x2 cells around the corner at this y). A sampled cell with fluid
 *       above it counts as height 1.0. Non-fluid samples are ignored, so a
 *       shoreline corner keeps the fluid's own height instead of being
 *       dragged to zero, while a step between a deep cell and a shallow
 *       neighbour becomes a slope. Side faces reuse the same corner
 *       heights for their top edge, so side and top always meet exactly.</li>
 *   <li><b>"Same fluid"</b> means both cells are {@link CellKind#FLUID}.
 *       {@code stateId} is deliberately not compared: its granularity is
 *       not in the contract, and if it encodes level, comparing it would
 *       put internal faces between every pair of different-depth cells.
 *       Cost: a water/lava interface gets no face. If the snapshot later
 *       exposes a fluid-type id, tighten {@link #sameFluid} only.</li>
 *   <li><b>Occlusion.</b> A face against a {@code FULL_OPAQUE} neighbour is
 *       culled only when that neighbour is also {@code fullCube}; an opaque
 *       non-cube (slab, stair) does not hide the fluid face behind it.
 *       This applies to the top face too, beyond the minimum rule
 *       (top suppressed under same fluid).</li>
 *   <li><b>Light</b> is taken from the neighbour cell the face looks into
 *       (above for top, the side neighbour, below for bottom), packed
 *       {@code block | sky << 8} to match {@code model.QuadDraft}. Tint is
 *       the fluid cell's own {@code tintArgb} on all four corners. Paint is
 *       {@code SurfacePaint.of(TRANSLUCENT)}.</li>
 *   <li><b>UVs</b> are unit 0..1 per face (top: x/z; sides: horizontal
 *       axis and height fraction). The snapshot carries no sprite/atlas
 *       info, so atlas remapping is a downstream seam, not done here.</li>
 *   <li><b>Coordinates</b> are section-local only (0..16); no section or
 *       world origin is ever added.</li>
 * </ul>
 *
 * <p>{@code faceDirection} uses lane 2's {@code PaintedQuad} encoding
 * (FACE_NEG_X=0, FACE_POS_X=1, FACE_NEG_Y=2, FACE_POS_Y=3, FACE_NEG_Z=4,
 * FACE_POS_Z=5); the {@code FACE_*} constants here are aliases of it.
 */
public final class FluidMesher {

    public static final int FACE_WEST = PaintedQuad.FACE_NEG_X;
    public static final int FACE_EAST = PaintedQuad.FACE_POS_X;
    public static final int FACE_DOWN = PaintedQuad.FACE_NEG_Y;
    public static final int FACE_UP = PaintedQuad.FACE_POS_Y;
    public static final int FACE_NORTH = PaintedQuad.FACE_NEG_Z;
    public static final int FACE_SOUTH = PaintedQuad.FACE_POS_Z;

    /** Exposed surface height of a full (8-eighths) cell. See class doc. */
    public static final float FULL_SURFACE_HEIGHT = 15.0f / 16.0f;

    private static final SurfacePaint PAINT = SurfacePaint.of(SurfaceKind.TRANSLUCENT);

    private FluidMesher() {
    }

    /**
     * Meshes every FLUID cell in the 16x16x16 section. Neighbour reads use
     * the snapshot's -1..16 halo. Returns an empty list if the snapshot is
     * cancelled before or during the pass (partial output is discarded;
     * the caller would throw it away anyway).
     */
    public static List<PaintedQuad> mesh(SectionData data) {
        Objects.requireNonNull(data, "data");
        List<PaintedQuad> out = new ArrayList<>();
        for (int y = 0; y < 16; y++) {
            if (data.cancelled()) {
                return List.of();
            }
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    CellView cell = data.cell(x, y, z);
                    if (cell.kind() == CellKind.FLUID) {
                        meshCell(data, x, y, z, cell, out);
                    }
                }
            }
        }
        return out;
    }

    private static void meshCell(SectionData data, int x, int y, int z,
                                 CellView cell, List<PaintedQuad> out) {
        CellView above = data.cell(x, y + 1, z);
        CellView below = data.cell(x, y - 1, z);
        boolean submerged = sameFluid(cell, above);

        // Corner heights, indexed [dx][dz] for dx,dz in {0,1}.
        float[][] corner = new float[2][2];
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                corner[dx][dz] = submerged ? 1.0f : cornerHeight(data, x, y, z, dx, dz);
            }
        }

        float x0 = x, x1 = x + 1.0f, z0 = z, z1 = z + 1.0f, y0 = y;

        // Top.
        if (!submerged && !occludes(above)) {
            out.add(quad(
                    new float[]{x0, y0 + corner[0][0], z0,
                                x0, y0 + corner[0][1], z1,
                                x1, y0 + corner[1][1], z1,
                                x1, y0 + corner[1][0], z0},
                    new float[]{0, 0, 0, 1, 1, 1, 1, 0},
                    cell, above, FACE_UP));
        }

        // Bottom.
        if (!sameFluid(cell, below) && !occludes(below)) {
            out.add(quad(
                    new float[]{x0, y0, z0,
                                x1, y0, z0,
                                x1, y0, z1,
                                x0, y0, z1},
                    new float[]{0, 0, 1, 0, 1, 1, 0, 1},
                    cell, below, FACE_DOWN));
        }

        // Sides. Top edge reuses corner heights so it meets the top quad.
        side(data, x, y, z, cell, FACE_NORTH,
                new float[]{x1, y0, z0, x0, y0, z0,
                            x0, y0 + corner[0][0], z0, x1, y0 + corner[1][0], z0},
                corner[0][0], corner[1][0], out);
        side(data, x, y, z, cell, FACE_SOUTH,
                new float[]{x0, y0, z1, x1, y0, z1,
                            x1, y0 + corner[1][1], z1, x0, y0 + corner[0][1], z1},
                corner[1][1], corner[0][1], out);
        side(data, x, y, z, cell, FACE_WEST,
                new float[]{x0, y0, z0, x0, y0, z1,
                            x0, y0 + corner[0][1], z1, x0, y0 + corner[0][0], z0},
                corner[0][1], corner[0][0], out);
        side(data, x, y, z, cell, FACE_EAST,
                new float[]{x1, y0, z1, x1, y0, z0,
                            x1, y0 + corner[1][0], z0, x1, y0 + corner[1][1], z1},
                corner[1][0], corner[1][1], out);
    }

    private static void side(SectionData data, int x, int y, int z, CellView cell,
                             int face, float[] positions,
                             float topHeightCorner2, float topHeightCorner3,
                             List<PaintedQuad> out) {
        int nx = x + (face == FACE_EAST ? 1 : face == FACE_WEST ? -1 : 0);
        int nz = z + (face == FACE_SOUTH ? 1 : face == FACE_NORTH ? -1 : 0);
        CellView neighbour = data.cell(nx, y, nz);
        if (sameFluid(cell, neighbour) || occludes(neighbour)) {
            return;
        }
        // v runs 0 at the cell floor to the corner height fraction at top.
        float[] uvs = {0, 0, 1, 0, 1, topHeightCorner2, 0, topHeightCorner3};
        out.add(quad(positions, uvs, cell, neighbour, face));
    }

    /**
     * Average surface height of the fluid cells sharing corner (dx,dz) of
     * cell (x,y,z): the 2x2 block of cells around that corner column.
     */
    private static float cornerHeight(SectionData data, int x, int y, int z, int dx, int dz) {
        float sum = 0.0f;
        int count = 0;
        for (int ox = dx - 1; ox <= dx; ox++) {
            for (int oz = dz - 1; oz <= dz; oz++) {
                CellView sample = data.cell(x + ox, y, z + oz);
                if (sample.kind() != CellKind.FLUID) {
                    continue;
                }
                boolean sampleSubmerged =
                        data.cell(x + ox, y + 1, z + oz).kind() == CellKind.FLUID;
                sum += sampleSubmerged ? 1.0f : surfaceHeight(sample.fluidHeightEighths());
                count++;
            }
        }
        // The cell itself is always one of the samples, so count >= 1.
        return count == 0 ? surfaceHeight(8) : sum / count;
    }

    /** Exposed surface height for a fluid depth in eighths. See class doc. */
    static float surfaceHeight(int eighths) {
        int clamped = Math.max(1, Math.min(8, eighths));
        return clamped >= 8 ? FULL_SURFACE_HEIGHT : clamped / 8.0f;
    }

    private static boolean sameFluid(CellView a, CellView b) {
        return a.kind() == CellKind.FLUID && b.kind() == CellKind.FLUID;
    }

    private static boolean occludes(CellView neighbour) {
        return neighbour.kind() == CellKind.FULL_OPAQUE && neighbour.fullCube();
    }

    private static PaintedQuad quad(float[] positions, float[] uvs,
                                    CellView cell, CellView lightSource, int face) {
        int packedLight = clampLight(lightSource.blockLight())
                | (clampLight(lightSource.skyLight()) << 8);
        int[] argb = new int[4];
        int[] light = new int[4];
        for (int i = 0; i < 4; i++) {
            argb[i] = cell.tintArgb();
            light[i] = packedLight;
        }
        return new PaintedQuad(positions, uvs, argb, light, PAINT, face);
    }

    private static int clampLight(int level) {
        return Math.max(0, Math.min(15, level));
    }
}
