package com.arzh.vexor.client.render.host.fluid;

import com.arzh.vexor.client.render.core.LocalQuad;
import com.arzh.vexor.client.render.draw.QuadPaint;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.host.mesher.PaintedQuad;
import com.arzh.vexor.client.render.model.QuadDraft;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * The seam between model-space quads ({@link QuadDraft}, block-local) and
 * section-space painted quads ({@link PaintedQuad}), plus the final encode
 * into {@link QuadVertexLayout} vertex bytes.
 *
 * <p><b>QuadDraft &lt;-&gt; PaintedQuad is lossless.</b> Positions are only
 * offset by the integer block position (exact in float at section scale);
 * UVs, per-corner ARGB, per-corner packed light ({@code block | sky << 8},
 * the same packing on both sides) and the {@code SurfacePaint} instance are
 * copied through unchanged. {@code faceDirection} is the draft normal's
 * dominant axis (lane 2's encoding only allows 0..5, so there is no
 * "unknown" value); the reverse conversion rebuilds the normal from
 * {@code faceDirection}, which is exact for axis-aligned faces and the one
 * documented approximation for diagonal quads (their true normal has no
 * field on {@code PaintedQuad}).
 *
 * <p><b>PaintedQuad -&gt; vertex bytes is layout-limited, not lossless.</b>
 * {@code QuadVertexLayout} (via {@code draw.QuadPaint}) stores one flat
 * light pair per quad, a u16 flags word, a u8 material index and an i8
 * normal; it has no room for per-corner light or the full
 * {@code SurfacePaint}. The encoder therefore:
 *
 * <ul>
 *   <li>writes positions through the layout's own encoder (i16 fixed point,
 *       1/256 block — exact for grid-aligned geometry);</li>
 *   <li>writes UVs exactly (f32);</li>
 *   <li>converts each corner's ARGB to the layout's R-in-lowest-byte colour
 *       packing — a byte permutation, value-exact;</li>
 *   <li>collapses per-corner light to corner 0's block/sky pair (flat
 *       lighting per face is the layout's stated model);</li>
 *   <li>maps {@code paint.emissive()} to {@code QuadPaint.FLAG_EMISSIVE};
 *       kind/shade/tint-slot/alpha-cutoff are not stored (kind is carried
 *       by which batch the quad is drawn in, per {@code LocalQuad});
 *       material index is 0 — assigning real material indices is the
 *       caller's atlas seam, not this class;</li>
 *   <li>derives the normal from {@code faceDirection}.</li>
 * </ul>
 */
public final class ModelSeam {

    private ModelSeam() {
    }

    /**
     * Converts a block-local draft at section-local block position
     * ({@code lx,ly,lz}) to a section-local painted quad. Only positions
     * change (offset by the block position); everything else is preserved
     * exactly.
     */
    public static PaintedQuad toPaintedQuad(QuadDraft draft, int lx, int ly, int lz) {
        Objects.requireNonNull(draft, "draft");
        float[] positions = new float[12];
        float[] uvs = new float[8];
        int[] argb = new int[4];
        int[] light = new int[4];
        for (int c = 0; c < 4; c++) {
            positions[c * 3] = draft.x(c) + lx;
            positions[c * 3 + 1] = draft.y(c) + ly;
            positions[c * 3 + 2] = draft.z(c) + lz;
            uvs[c * 2] = draft.u(c);
            uvs[c * 2 + 1] = draft.v(c);
            argb[c] = draft.argb(c);
            light[c] = draft.light(c);
        }
        return new PaintedQuad(positions, uvs, argb, light, draft.paint(),
                faceDirectionOf(draft.normalX(), draft.normalY(), draft.normalZ()));
    }

    /**
     * Inverse of {@link #toPaintedQuad}: subtracts the block position and
     * rebuilds a draft. UV/ARGB/light/paint round-trip exactly; the normal
     * is rebuilt from {@code faceDirection} (exact when axis-aligned).
     * Throws if the un-offset positions fall outside QuadDraft's
     * block-local range, which means the quad did not come from that block.
     */
    public static QuadDraft toQuadDraft(PaintedQuad quad, int lx, int ly, int lz) {
        Objects.requireNonNull(quad, "quad");
        float[] n = normalOf(quad.faceDirection());
        QuadDraft.DraftBuilder builder = QuadDraft.builder(quad.paint()).normal(n[0], n[1], n[2]);
        for (int c = 0; c < 4; c++) {
            int packed = quad.light()[c];
            builder.corner(c,
                    quad.positions()[c * 3] - lx,
                    quad.positions()[c * 3 + 1] - ly,
                    quad.positions()[c * 3 + 2] - lz,
                    quad.uvs()[c * 2], quad.uvs()[c * 2 + 1],
                    quad.argb()[c],
                    packed & 0xFF, (packed >>> 8) & 0xFF);
        }
        return builder.build();
    }

    /**
     * Encodes one painted quad to {@link QuadVertexLayout#QUAD_BYTES} bytes
     * using the layout's own encoder. See class doc for exactly what the
     * layout keeps and what it collapses.
     */
    public static byte[] encode(PaintedQuad quad) {
        Objects.requireNonNull(quad, "quad");
        LocalQuad local = new LocalQuad(quad.positions().clone(), quad.paint().kind());

        int[] colours = new int[4];
        for (int c = 0; c < 4; c++) {
            int argb = quad.argb()[c];
            colours[c] = QuadPaint.packColour(
                    (argb >>> 16) & 0xFF, // r
                    (argb >>> 8) & 0xFF,  // g
                    argb & 0xFF,          // b
                    (argb >>> 24) & 0xFF  // a
            );
        }
        int flatLight = quad.light()[0];
        float[] n = normalOf(quad.faceDirection());
        int flags = quad.paint().emissive() ? QuadPaint.FLAG_EMISSIVE : 0;
        QuadPaint paint = new QuadPaint(
                quad.uvs().clone(), colours,
                clampLight(flatLight & 0xFF), clampLight((flatLight >>> 8) & 0xFF),
                n[0], n[1], n[2],
                0, flags);
        ByteBuffer buffer = QuadVertexLayout.encodeToBuffer(local, paint);
        byte[] bytes = new byte[QuadVertexLayout.QUAD_BYTES];
        buffer.get(bytes);
        return bytes;
    }

    /**
     * Dominant-axis face for a normal. Exact for axis-aligned normals;
     * diagonal normals snap to their largest component (PaintedQuad's
     * faceDirection has no diagonal/unknown value).
     */
    static int faceDirectionOf(float nx, float ny, float nz) {
        float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
        if (ay >= ax && ay >= az) {
            return ny >= 0 ? FluidMesher.FACE_UP : FluidMesher.FACE_DOWN;
        }
        if (az >= ax) {
            return nz >= 0 ? FluidMesher.FACE_SOUTH : FluidMesher.FACE_NORTH;
        }
        return nx >= 0 ? FluidMesher.FACE_EAST : FluidMesher.FACE_WEST;
    }

    /** Unit normal for a faceDirection; +Y for out-of-range input. */
    static float[] normalOf(int faceDirection) {
        return switch (faceDirection) {
            case FluidMesher.FACE_DOWN -> new float[]{0, -1, 0};
            case FluidMesher.FACE_NORTH -> new float[]{0, 0, -1};
            case FluidMesher.FACE_SOUTH -> new float[]{0, 0, 1};
            case FluidMesher.FACE_WEST -> new float[]{-1, 0, 0};
            case FluidMesher.FACE_EAST -> new float[]{1, 0, 0};
            default -> new float[]{0, 1, 0}; // FACE_UP (and any out-of-range value)
        };
    }

    private static int clampLight(int level) {
        return Math.max(0, Math.min(15, level));
    }
}
