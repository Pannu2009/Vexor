package com.arzh.vexor.client.render.host.mc;

/*
 * COMPILE-UNVERIFIED — lane 8 platform adapter sketch.
 *
 * Separate src/platform source root, excluded from the pure-Java compile.
 * NOT compiled against Minecraft 1.21.1 / NeoForge 21.1.x jars, NOT run
 * in game. Uncertain API signatures carry numbered "// VERIFY V-nn"
 * comments, listed in docs/PLATFORM.md and lanes/lane8-platform.md.
 * Host/model types are coded against their landed shapes.
 *
 * Original code written for VEXOR. Standard Minecraft/NeoForge API names
 * only; no third-party renderer code, names, or constants.
 */

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.host.mesher.PaintedQuad;
import com.arzh.vexor.client.render.model.QuadDraft;
import com.arzh.vexor.client.render.model.SurfacePaint;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

import java.util.Objects;
import java.util.function.IntUnaryOperator;

/**
 * Converts a vanilla baked model quad into VEXOR's {@link QuadDraft}
 * without dropping data at the boundary.
 *
 * <h2>The lossy seam this closes</h2>
 * A geometry-only conversion (positions + UV) silently loses per-corner
 * colour, per-corner light, tint index, shade/AO flags, face direction,
 * and sprite identity — and the consumer then re-derives or drops them.
 * Here every field is either carried into the draft, carried into
 * {@link AdaptedQuad} alongside it, or explicitly named as not carried:
 *
 * <table>
 *   <caption>Field-by-field carry</caption>
 *   <tr><th>BakedQuad / vertex data</th><th>Where it lands</th></tr>
 *   <tr><td>4 corner positions (block-local)</td>
 *       <td>QuadDraft corners, unchanged, winding order preserved</td></tr>
 *   <tr><td>4 corner UVs</td><td>QuadDraft corners, unchanged</td></tr>
 *   <tr><td>4 corner colours</td>
 *       <td>QuadDraft ARGB (channel order converted, see below), tint
 *       applied per {@link TintHandling}</td></tr>
 *   <tr><td>4 corner light values</td>
 *       <td>QuadDraft light, unpacked to block/sky 0..15 per corner —
 *       per-corner, not averaged to one value</td></tr>
 *   <tr><td>vertex normal</td>
 *       <td>QuadDraft normal (first corner's; baked quads are planar).
 *       Falls back to the face direction, then to winding.</td></tr>
 *   <tr><td>tint index</td>
 *       <td>SurfacePaint tint slot (when it fits) AND
 *       AdaptedQuad.tintIndex (always, even out of slot range)</td></tr>
 *   <tr><td>shade flag</td>
 *       <td>SurfacePaint shade style DIRECTIONAL vs PLAIN, AND
 *       AdaptedQuad.shade</td></tr>
 *   <tr><td>ambient-occlusion flag</td>
 *       <td>AdaptedQuad.ambientOcclusion only — SurfacePaint has no AO
 *       channel, so it is preserved here rather than dropped; the
 *       mesher decides what to do with it</td></tr>
 *   <tr><td>face direction</td>
 *       <td>AdaptedQuad.face (PaintedQuad face numbering, -1 = none)</td></tr>
 *   <tr><td>sprite</td>
 *       <td>AdaptedQuad.spriteName (namespaced id string, may be null
 *       if the sprite has no name)</td></tr>
 *   <tr><td>render type / surface kind</td>
 *       <td>NOT on a BakedQuad — the caller must supply it (see
 *       {@link #adapt}). Guessing it here would be the lossy move.</td></tr>
 *   <tr><td>light emission (NeoForge quad extension, if present)</td>
 *       <td>NOT carried — no verified accessor; see VERIFY V-27. Caller
 *       that knows a block emits light sets emissive paint itself.</td></tr>
 * </table>
 *
 * <h2>Vertex layout assumption</h2>
 * BakedQuad vertices are read as the vanilla block vertex format:
 * 8 ints per corner — position xyz (float bits), colour, UV (float
 * bits), packed light, normal + padding. If a modded model supplies a
 * different format, this adapter is the wrong tool and says so by
 * rejecting vertex arrays that are not 32 ints.
 */
public final class ModelQuadAdapter {

    /** Ints per corner in the assumed block vertex format. */
    static final int INTS_PER_CORNER = 8;
    /** Corners per quad. */
    static final int CORNERS = 4;

    private ModelQuadAdapter() {
    }

    /**
     * How resolved tint colour interacts with the tint slot. The one
     * rule that matters: tint must be applied exactly once downstream.
     */
    public enum TintHandling {
        /**
         * Default. Resolved tint is multiplied into corner ARGB now,
         * and the tint slot is still recorded as provenance. Downstream
         * must NOT apply tint again for quads adapted this way.
         */
        BAKE_INTO_ARGB_KEEP_SLOT,
        /**
         * Corner ARGB stays untinted; downstream applies tint by slot.
         * Use only when the mesher is known to resolve slots.
         */
        KEEP_SLOT_ONLY,
        /**
         * Tint baked into ARGB and slot cleared. For consumers that
         * would otherwise double-apply.
         */
        BAKE_ONLY
    }

    /**
     * A converted quad plus everything QuadDraft cannot hold. Nothing
     * from the source quad is dropped without appearing here or in the
     * class-level table.
     *
     * @param draft            the QuadDraft (block-local, no origin)
     * @param face             PaintedQuad face numbering
     *                         (0=-X,1=+X,2=-Y,3=+Y,4=-Z,5=+Z), -1 if the
     *                         source quad had no face direction
     * @param tintIndex        source tint index, -1 = untinted
     * @param shade            source shade flag
     * @param ambientOcclusion source AO flag
     * @param spriteName       sprite namespaced id, or null
     */
    public record AdaptedQuad(QuadDraft draft, int face, int tintIndex,
                              boolean shade, boolean ambientOcclusion,
                              String spriteName) {
    }

    /**
     * Adapt one baked quad.
     *
     * @param quad         source quad
     * @param kind         surface kind from the caller's render-type
     *                     knowledge (e.g. ChunkSnapshotter's mapping);
     *                     a BakedQuad does not carry it
     * @param alphaCutoff  alpha-test threshold for CUTOUT, 0 otherwise
     * @param tintResolver maps tint index to packed ARGB tint colour;
     *                     only called when the quad is tinted. Typically
     *                     backed by BlockColors at the block position.
     *                     May be null if the caller knows no quad is
     *                     tinted — a tinted quad with a null resolver is
     *                     an error, not silently white.
     * @param tintHandling see {@link TintHandling}
     */
    public static AdaptedQuad adapt(BakedQuad quad, SurfaceKind kind,
                                    float alphaCutoff,
                                    IntUnaryOperator tintResolver,
                                    TintHandling tintHandling) {
        Objects.requireNonNull(quad, "quad");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(tintHandling, "tintHandling");

        int[] vertices = quad.getVertices();
        // VERIFY V-20: BakedQuad.getVertices() returns int[] in the
        // block vertex format (8 ints/corner, 32 total): position xyz
        // float bits, colour, uv float bits, packed light, normal.
        if (vertices == null || vertices.length != INTS_PER_CORNER * CORNERS) {
            throw new IllegalArgumentException(
                    "expected " + (INTS_PER_CORNER * CORNERS)
                            + " vertex ints, got "
                            + (vertices == null ? "null" : vertices.length));
        }

        int tintIndex = quad.getTintIndex();
        // VERIFY V-21: BakedQuad.getTintIndex(), -1 = untinted.
        boolean shade = quad.isShade();
        // VERIFY V-22: BakedQuad.isShade() name (vs hasShade/getShade).
        boolean ambientOcclusion = quad.hasAmbientOcclusion();
        // VERIFY V-23: BakedQuad.hasAmbientOcclusion() exists in 1.21.1.
        Direction direction = quad.getDirection();
        // VERIFY V-24: BakedQuad.getDirection() returns Direction,
        // possibly null for non-face-aligned quads.
        String spriteName = spriteNameOf(quad);

        int tintArgb = 0xFFFFFFFF;
        if (tintIndex >= 0 && tintHandling != TintHandling.KEEP_SLOT_ONLY) {
            if (tintResolver == null) {
                throw new IllegalArgumentException(
                        "tinted quad (tintIndex " + tintIndex
                                + ") adapted without a tint resolver");
            }
            tintArgb = tintResolver.applyAsInt(tintIndex);
        }

        SurfacePaint paint = SurfacePaint.of(kind)
                .withShade(shade
                        ? SurfacePaint.ShadeStyle.DIRECTIONAL
                        : SurfacePaint.ShadeStyle.PLAIN)
                .withAlphaCutoff(alphaCutoff);
        if (tintHandling != TintHandling.BAKE_ONLY
                && tintIndex >= 0
                && tintIndex <= SurfacePaint.MAX_TINT_SLOT) {
            paint = paint.withTintSlot(tintIndex);
        }
        // Tint index beyond MAX_TINT_SLOT: slot stays NO_TINT but the
        // real index survives on AdaptedQuad and tint is still baked
        // (unless KEEP_SLOT_ONLY, where such a quad cannot be honoured
        // downstream and the caller must check AdaptedQuad.tintIndex).

        QuadDraft.DraftBuilder builder = QuadDraft.builder(paint);
        for (int corner = 0; corner < CORNERS; corner++) {
            int base = corner * INTS_PER_CORNER;
            float x = Float.intBitsToFloat(vertices[base]);
            float y = Float.intBitsToFloat(vertices[base + 1]);
            float z = Float.intBitsToFloat(vertices[base + 2]);
            int argb = vertexColourToArgb(vertices[base + 3]);
            float u = Float.intBitsToFloat(vertices[base + 4]);
            float v = Float.intBitsToFloat(vertices[base + 5]);
            int packedLight = vertices[base + 6];
            int blockLight = blockLightOf(packedLight);
            int skyLight = skyLightOf(packedLight);
            if (tintIndex >= 0 && tintHandling != TintHandling.KEEP_SLOT_ONLY) {
                argb = multiplyArgb(argb, tintArgb);
            }
            // QuadDraft validates block-local range (-1..2) and light
            // range; out-of-range model data fails here, at the seam,
            // where the caller can fail open per section — never
            // silently clamped into wrong geometry.
            builder.corner(corner, x, y, z, u, v, argb, blockLight, skyLight);
        }

        float[] normal = normalOf(vertices, direction);
        if (normal != null) {
            builder.normal(normal[0], normal[1], normal[2]);
        }
        // else: builder derives the normal from winding.

        return new AdaptedQuad(builder.build(), faceOf(direction),
                tintIndex, shade, ambientOcclusion, spriteName);
    }

    /** Convenience: untinted-or-white, default tint handling. */
    public static AdaptedQuad adapt(BakedQuad quad, SurfaceKind kind,
                                    IntUnaryOperator tintResolver) {
        return adapt(quad, kind, kind == SurfaceKind.CUTOUT ? 0.5f : 0.0f,
                tintResolver, TintHandling.BAKE_INTO_ARGB_KEEP_SLOT);
        // The 0.5 cutout threshold is a starting value for the caller to
        // override, not a claim about any other renderer's constant.
    }

    /**
     * Bridge to the mesher's section-local quad: translate block-local
     * positions by the block's offset inside its section (0..15 each
     * axis). UV, ARGB, per-corner light and paint travel unchanged —
     * this is the second half of the non-lossy seam. Section origin is
     * still never added; that happens once at draw time.
     *
     * @throws IllegalStateException if the quad has no face direction
     *         (PaintedQuad requires 0..5); caller derives or drops it
     *         under fail-open, it is not guessed here.
     */
    public static PaintedQuad toPaintedQuad(AdaptedQuad adapted,
                                            int blockX, int blockY, int blockZ) {
        Objects.requireNonNull(adapted, "adapted");
        if (adapted.face() < 0) {
            throw new IllegalStateException(
                    "quad has no face direction; cannot build PaintedQuad");
        }
        QuadDraft draft = adapted.draft();
        float[] positions = new float[CORNERS * 3];
        float[] uvs = new float[CORNERS * 2];
        int[] argb = new int[CORNERS];
        int[] light = new int[CORNERS];
        for (int corner = 0; corner < CORNERS; corner++) {
            positions[corner * 3] = draft.x(corner) + blockX;
            positions[corner * 3 + 1] = draft.y(corner) + blockY;
            positions[corner * 3 + 2] = draft.z(corner) + blockZ;
            uvs[corner * 2] = draft.u(corner);
            uvs[corner * 2 + 1] = draft.v(corner);
            argb[corner] = draft.argb(corner);
            light[corner] = draft.light(corner);
        }
        return new PaintedQuad(positions, uvs, argb, light,
                draft.paint(), adapted.face());
    }

    /**
     * Direction to PaintedQuad face numbering
     * (0=-X, 1=+X, 2=-Y, 3=+Y, 4=-Z, 5=+Z). Null maps to -1.
     * Deliberately a switch, not ordinal arithmetic: Direction's
     * declaration order is not part of this contract.
     */
    public static int faceOf(Direction direction) {
        if (direction == null) {
            return -1;
        }
        // VERIFY V-25: Direction constants DOWN/UP/NORTH/SOUTH/WEST/EAST
        // and their axis meanings (WEST=-X, EAST=+X, NORTH=-Z, SOUTH=+Z).
        return switch (direction) {
            case WEST -> PaintedQuad.FACE_NEG_X;
            case EAST -> PaintedQuad.FACE_POS_X;
            case DOWN -> PaintedQuad.FACE_NEG_Y;
            case UP -> PaintedQuad.FACE_POS_Y;
            case NORTH -> PaintedQuad.FACE_NEG_Z;
            case SOUTH -> PaintedQuad.FACE_POS_Z;
        };
    }

    /**
     * Vertex colour int to packed ARGB. Vanilla vertex colours are
     * stored with red in the low byte (ABGR order in the int); QuadDraft
     * wants ARGB, so red and blue swap. Isolated in one method because
     * this is exactly the kind of detail mappings/version changes flip.
     */
    static int vertexColourToArgb(int vertexColour) {
        // VERIFY V-26: channel order of the colour int in BakedQuad
        // vertices in 1.21.1 (assumed ABGR: A high byte, then B, G, R
        // low). If it is already ARGB, this method becomes identity —
        // check against a known red/blue block before trusting colour.
        int a = (vertexColour >>> 24) & 0xFF;
        int b = (vertexColour >>> 16) & 0xFF;
        int g = (vertexColour >>> 8) & 0xFF;
        int r = vertexColour & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Block light from packed vertex light. Vanilla packs light as
     * {@code (block << 4) | (sky << 20)} in the vertex int.
     */
    static int blockLightOf(int packedLight) {
        // VERIFY V-27: packed-light layout in BakedQuad vertices
        // (assumed block level at bits 4..7, sky at bits 20..23, i.e.
        // LightTexture packing). Also verify whether NeoForge's quad
        // extension exposes light emission (not carried; see class doc).
        return (packedLight >> 4) & 0xF;
    }

    /** Sky light from packed vertex light; see {@link #blockLightOf}. */
    static int skyLightOf(int packedLight) {
        return (packedLight >> 20) & 0xF;
    }

    /** Per-channel multiply of two packed ARGB colours, alpha included. */
    static int multiplyArgb(int argb, int tintArgb) {
        int a = mul255((argb >>> 24) & 0xFF, (tintArgb >>> 24) & 0xFF);
        int r = mul255((argb >>> 16) & 0xFF, (tintArgb >>> 16) & 0xFF);
        int g = mul255((argb >>> 8) & 0xFF, (tintArgb >>> 8) & 0xFF);
        int b = mul255(argb & 0xFF, tintArgb & 0xFF);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int mul255(int a, int b) {
        return (a * b + 127) / 255;
    }

    /**
     * Face normal: first corner's vertex normal if present and non-zero,
     * else the face direction's step, else null (winding-derived).
     * Vertex normal is three signed bytes in the low 24 bits of the
     * last vertex int, scaled by 127.
     */
    private static float[] normalOf(int[] vertices, Direction direction) {
        int packed = vertices[7];
        // VERIFY V-28: normal packing in the block vertex format
        // (assumed x/y/z signed bytes low-to-high in the 8th int,
        // value/127; 4th byte padding). If absent/zero in baked quads,
        // the direction fallback below is the real path.
        float nx = (byte) (packed & 0xFF) / 127.0f;
        float ny = (byte) ((packed >> 8) & 0xFF) / 127.0f;
        float nz = (byte) ((packed >> 16) & 0xFF) / 127.0f;
        if (nx != 0.0f || ny != 0.0f || nz != 0.0f) {
            return new float[]{nx, ny, nz};
        }
        if (direction != null) {
            // VERIFY V-29: Direction.getStepX/Y/Z() exist.
            return new float[]{direction.getStepX(), direction.getStepY(),
                    direction.getStepZ()};
        }
        return null;
    }

    private static String spriteNameOf(BakedQuad quad) {
        try {
            Object sprite = quad.getSprite();
            // VERIFY V-30: BakedQuad.getSprite() returns
            // TextureAtlasSprite; sprite.contents().name() returns a
            // ResourceLocation whose toString is "namespace:path".
            if (sprite == null) {
                return null;
            }
            return quad.getSprite().contents().name().toString();
        } catch (RuntimeException e) {
            // Sprite identity is provenance, never worth failing a mesh.
            return null;
        }
    }
}
