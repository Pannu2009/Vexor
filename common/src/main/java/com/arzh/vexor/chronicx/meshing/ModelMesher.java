/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.3-4.6.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * Meshes baked block models in a section: honours each quad's authored
 * cull direction against the neighbour shell, bakes smooth or flat
 * lighting with AO, applies tint once, and separates quads by layer.
 *
 * <p>Rules:
 * <ul>
 *   <li>Null or empty model: no geometry (block-entity-rendered blocks).</li>
 *   <li>Culled quad: dropped when the neighbour in its cull direction
 *       fully occludes. Unculled quad: always emitted, double-sided.</li>
 *   <li>Lighting direction is the quad's authored normal if present, else
 *       its cull direction, else the dominant axis of its geometric
 *       normal. A degenerate (zero-area) quad is skipped, never a crash:
 *       a malformed mod model degrades to missing geometry for that quad.</li>
 *   <li>Meshing is a pure function of the snapshot: same input, same
 *       output, in a stable cell-then-quad order.</li>
 * </ul>
 *
 * <p>Stateless and thread-safe; workers mesh from snapshots only.
 */
public final class ModelMesher {

    public LayeredMeshResult mesh(CellView view, TintSource tints, boolean smoothLighting) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(tints, "tints");
        LayeredMeshResult.Collector out = new LayeredMeshResult.Collector();

        for (int y = 0; y < CellView.SIZE; y++) {
            for (int z = 0; z < CellView.SIZE; z++) {
                for (int x = 0; x < CellView.SIZE; x++) {
                    BakedModel model = view.modelAt(x, y, z);
                    if (model == null || model.isEmpty()) {
                        continue;
                    }
                    for (BakedQuad quad : model.quads()) {
                        emitQuad(view, tints, smoothLighting, x, y, z, quad, out);
                    }
                }
            }
        }
        return out.build();
    }

    private void emitQuad(CellView view, TintSource tints, boolean smooth,
                          int x, int y, int z, BakedQuad quad,
                          LayeredMeshResult.Collector out) {
        Direction cull = quad.cullDirection();
        if (cull != null && view.occludes(x + cull.dx(), y + cull.dy(), z + cull.dz())) {
            return;
        }
        Direction facing = quad.normalDirection() != null
                ? quad.normalDirection()
                : (cull != null ? cull : dominantNormal(quad));
        if (facing == null) {
            return; // degenerate quad: skip rather than crash the worker
        }

        float[] positions = new float[12];
        for (int i = 0; i < 4; i++) {
            positions[i * 3] = x + quad.position(i, 0);
            positions[i * 3 + 1] = y + quad.position(i, 1);
            positions[i * 3 + 2] = z + quad.position(i, 2);
        }

        FaceLighting.Result lighting = FaceLighting.light(
                facing, x, y, z, view, smooth, quad.shade(), quad.emissive());
        int tint = QuadEmitter.tintFor(tints, x, y, z, quad.tintIndex());
        out.add(QuadEmitter.emit(x, y, z, quad.layer(), quad.spriteId(), facing,
                cull == null, positions, quad.uvs(), lighting, tint));
    }

    /**
     * Dominant axis direction of the geometric normal
     * {@code (v1-v0) x (v2-v1)}, or null for a degenerate quad.
     */
    static Direction dominantNormal(BakedQuad quad) {
        float ax = quad.position(1, 0) - quad.position(0, 0);
        float ay = quad.position(1, 1) - quad.position(0, 1);
        float az = quad.position(1, 2) - quad.position(0, 2);
        float bx = quad.position(2, 0) - quad.position(1, 0);
        float by = quad.position(2, 1) - quad.position(1, 1);
        float bz = quad.position(2, 2) - quad.position(1, 2);
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float axAbs = Math.abs(nx);
        float ayAbs = Math.abs(ny);
        float azAbs = Math.abs(nz);
        if (axAbs < 1e-9f && ayAbs < 1e-9f && azAbs < 1e-9f) {
            return null;
        }
        if (axAbs >= ayAbs && axAbs >= azAbs) {
            return nx >= 0 ? Direction.POS_X : Direction.NEG_X;
        }
        if (ayAbs >= azAbs) {
            return ny >= 0 ? Direction.POS_Y : Direction.NEG_Y;
        }
        return nz >= 0 ? Direction.POS_Z : Direction.NEG_Z;
    }
}
