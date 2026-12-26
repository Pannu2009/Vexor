package com.arzh.vexor.client.render.host.terrain;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.host.fluid.ModelSeam;
import com.arzh.vexor.client.render.host.mesher.MeshResult;
import com.arzh.vexor.client.render.host.mesher.PaintedQuad;

import java.util.List;
import java.util.Objects;

/**
 * Encodes mesher output into kind-grouped vertex bytes
 * ({@link EncodedSectionMesh}): block-mesher quads partitioned by
 * {@code paint.kind()}, fluid quads appended to the translucent group.
 *
 * <p>Per-quad encoding is {@code host.fluid.ModelSeam.encode} — the
 * tree's existing PaintedQuad → QuadVertexLayout seam, with its
 * documented losses (flat per-quad light, material index 0, kind carried
 * by grouping rather than stored per vertex). UVs pass through
 * unchanged: they are unit UVs today, see {@link AtlasGate}.
 *
 * <p>Translucent quads are <em>not</em> depth-sorted here. Sorting at
 * bake time would bake in one camera position; the blend module's
 * per-frame resort needs quad-level data the encoded bytes no longer
 * carry. The coordinator orders translucent <em>sections</em>
 * far-to-near, which is the coarse half of the problem; intra-section
 * translucent order remains mesher order (documented artefact).
 *
 * <p>Stateless and thread-safe; called on meshing workers.
 */
public final class SectionMeshEncoder {

    private SectionMeshEncoder() {
    }

    /**
     * @param blockMesh  BlockMesher result (must not be cancelled)
     * @param fluidQuads FluidMesher quads for the same snapshot
     * @param portalMask PortalProducer mask for the same snapshot
     * @param fingerprint snapshot fingerprint (dirty polling)
     * @param generation invalidation generation captured at submit time
     */
    public static EncodedSectionMesh encode(
            com.arzh.vexor.client.render.core.SectionAddress section,
            MeshResult blockMesh,
            List<PaintedQuad> fluidQuads,
            long portalMask,
            long fingerprint,
            long generation) {
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(blockMesh, "blockMesh");
        Objects.requireNonNull(fluidQuads, "fluidQuads");
        if (blockMesh.cancelled()) {
            throw new IllegalArgumentException(
                    "cancelled MeshResult is partial; caller must discard it");
        }

        int opaque = 0;
        int cutout = 0;
        int translucent = 0;
        for (PaintedQuad quad : blockMesh.quads()) {
            switch (quad.paint().kind()) {
                case OPAQUE -> opaque++;
                case CUTOUT -> cutout++;
                case TRANSLUCENT -> translucent++;
            }
        }
        // Cross-check against the mesher's own counts: a mismatch means
        // one of the two counts is lying and draw ranges would be wrong.
        if (opaque != blockMesh.opaqueCount()
                || cutout != blockMesh.cutoutCount()
                || translucent != blockMesh.translucentCount()) {
            throw new IllegalStateException("MeshResult counts disagree with quads: "
                    + "counted " + opaque + "/" + cutout + "/" + translucent
                    + " vs reported " + blockMesh.opaqueCount() + "/"
                    + blockMesh.cutoutCount() + "/" + blockMesh.translucentCount());
        }
        for (PaintedQuad quad : fluidQuads) {
            if (quad.paint().kind() != SurfaceKind.TRANSLUCENT) {
                throw new IllegalArgumentException(
                        "fluid quad with non-translucent paint: " + quad.paint().kind());
            }
        }
        translucent += fluidQuads.size();

        int total = opaque + cutout + translucent;
        byte[] bytes = new byte[total * QuadVertexLayout.QUAD_BYTES];
        int opaqueCursor = 0;
        int cutoutCursor = opaque;
        int translucentCursor = opaque + cutout;
        for (PaintedQuad quad : blockMesh.quads()) {
            int slot = switch (quad.paint().kind()) {
                case OPAQUE -> opaqueCursor++;
                case CUTOUT -> cutoutCursor++;
                case TRANSLUCENT -> translucentCursor++;
            };
            writeQuad(bytes, slot, quad);
        }
        for (PaintedQuad quad : fluidQuads) {
            writeQuad(bytes, translucentCursor++, quad);
        }

        return new EncodedSectionMesh(section, bytes, opaque, cutout,
                translucent, portalMask, fingerprint, generation);
    }

    private static void writeQuad(byte[] bytes, int slot, PaintedQuad quad) {
        byte[] encoded = ModelSeam.encode(quad);
        System.arraycopy(encoded, 0, bytes,
                slot * QuadVertexLayout.QUAD_BYTES, encoded.length);
    }
}
