package com.arzh.vexor.client.render.host.terrain;

import java.util.Locale;
import java.util.Optional;

/**
 * The atlas-UV gate, stated honestly.
 *
 * <p>Today's mesher output cannot be textured correctly, and no amount of
 * wiring downstream can fix that:
 *
 * <ul>
 *   <li>{@code host.mesher.BlockMesher} emits full-face unit UVs
 *       ({@code 0..1}) and {@code PaintedQuad} carries no block-state id,
 *       no sprite identity and no face-texture choice. By the time a quad
 *       exists, which atlas sprite it should sample is unrecoverable.</li>
 *   <li>{@code host.fluid.FluidMesher} does the same for water/lava.</li>
 *   <li>{@code host.mc.ModelQuadAdapter} quads <em>do</em> carry atlas UVs
 *       (copied from the baked quad) plus a sprite name, but nothing in
 *       the tree feeds model quads into the section mesher yet: there is
 *       no per-cell model lookup in the snapshot ({@code CellView} has a
 *       {@code stateId} but no model/quad source is wired to it).</li>
 * </ul>
 *
 * <p>So {@link #ATLAS_UV_AVAILABLE} is {@code false}, and draw-attempt
 * mode is blocked by default. The only way to issue draws today is to
 * explicitly opt into {@link Policy#ALLOW_UNIT_UV_DEBUG}, which samples
 * the whole block atlas per face — visibly wrong, useful only to prove
 * geometry, transforms, pass order and GL state handling on screen.
 *
 * <p>Closing the gap needs a mesher-level change, in order of preference:
 * (1) mesh from baked models via ModelQuadAdapter (atlas UVs arrive with
 * the quad; also fixes non-full-cube geometry), or (2) add
 * {@code stateId} + face to PaintedQuad and a sprite-rect resolver keyed
 * by (stateId, face) applied in {@link SectionMeshEncoder}. Until one of
 * those lands, this gate must stay.
 */
public final class AtlasGate {

    /** True only when meshed quads carry real atlas UVs. Not yet. */
    public static final boolean ATLAS_UV_AVAILABLE = false;

    public enum Policy {
        /** Default: refuse to draw until atlas UVs exist. */
        REQUIRE_ATLAS_UV,
        /** Explicit debug opt-in: draw with unit UVs (wrong texture). */
        ALLOW_UNIT_UV_DEBUG;

        public static Policy parse(String raw) {
            if (raw == null) {
                return REQUIRE_ATLAS_UV;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "allow-unit-uv-debug", "allow_unit_uv_debug", "unit-uv-debug" ->
                        ALLOW_UNIT_UV_DEBUG;
                default -> REQUIRE_ATLAS_UV;
            };
        }
    }

    private AtlasGate() {
    }

    /**
     * Empty when drawing is allowed by the atlas policy; otherwise the
     * human-readable reason drawing is blocked (for logs/overlay).
     */
    public static Optional<String> drawBlockReason(Policy policy) {
        if (ATLAS_UV_AVAILABLE) {
            return Optional.empty();
        }
        if (policy == Policy.ALLOW_UNIT_UV_DEBUG) {
            return Optional.empty();
        }
        return Optional.of("atlas UVs unavailable: mesher emits unit UVs and "
                + "PaintedQuad carries no sprite/state identity; set "
                + "terrain.atlas=allow-unit-uv-debug for a geometry-only draw test");
    }
}
