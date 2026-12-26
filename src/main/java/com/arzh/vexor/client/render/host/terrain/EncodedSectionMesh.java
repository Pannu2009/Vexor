package com.arzh.vexor.client.render.host.terrain;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;

import java.util.Objects;

/**
 * One section's encoded vertex bytes, grouped by surface kind:
 * all opaque quads first, then cutout, then translucent (fluid quads are
 * part of the translucent group). Grouping at encode time is what lets
 * the draw side issue one arena range per (section, kind) — the split
 * {@code bake.BakePayload} cannot express (bytes + total count only),
 * which is why the unified {@code RenderPipeline} draws everything as
 * OPAQUE.
 *
 * <p>The vault stores only {@link #vertexBytes()} inside a
 * {@code vault.MeshPayload}; the per-kind counts travel with the
 * coordinator's resident record. If the vault payload is re-uploaded
 * after arena eviction, the counts must come from that record — they
 * cannot be recovered from the bytes alone.
 */
public record EncodedSectionMesh(
        SectionAddress section,
        byte[] vertexBytes,
        int opaqueQuads,
        int cutoutQuads,
        int translucentQuads,
        long portalMask,
        long fingerprint,
        long generation) {

    public EncodedSectionMesh {
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(vertexBytes, "vertexBytes");
        if (opaqueQuads < 0 || cutoutQuads < 0 || translucentQuads < 0) {
            throw new IllegalArgumentException("quad counts must not be negative");
        }
        int total = opaqueQuads + cutoutQuads + translucentQuads;
        if (vertexBytes.length != total * QuadVertexLayout.QUAD_BYTES) {
            throw new IllegalArgumentException("vertexBytes length "
                    + vertexBytes.length + " != " + total + " quads * "
                    + QuadVertexLayout.QUAD_BYTES + " bytes");
        }
    }

    public int quadCount() {
        return opaqueQuads + cutoutQuads + translucentQuads;
    }

    public int quadCount(SurfaceKind kind) {
        return switch (kind) {
            case OPAQUE -> opaqueQuads;
            case CUTOUT -> cutoutQuads;
            case TRANSLUCENT -> translucentQuads;
        };
    }

    /** Byte offset of a kind's group inside {@link #vertexBytes()}. */
    public int groupOffsetBytes(SurfaceKind kind) {
        int quadsBefore = switch (kind) {
            case OPAQUE -> 0;
            case CUTOUT -> opaqueQuads;
            case TRANSLUCENT -> opaqueQuads + cutoutQuads;
        };
        return quadsBefore * QuadVertexLayout.QUAD_BYTES;
    }

    public boolean isEmpty() {
        return quadCount() == 0;
    }
}
