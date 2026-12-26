/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of the pipeline state one draw needs.
 *
 * <p>Ids are opaque handles owned by the integrating renderer (shader program,
 * texture/atlas, ...). {@code -1} means "none" and is an explicit unbind the
 * sink must perform, never "leave whatever is bound" — otherwise the tracker
 * would record {@code -1} as applied while hardware still holds the old
 * shader/texture. Equality of this record is the
 * batching key, so the integrator must map every state bit that affects output
 * into these fields (or extend the record) — two draws that compare equal here
 * are assumed interchangeable as far as pipeline state goes.
 */
public record RenderState(
        int shaderId,
        int textureId,
        BlendMode blend,
        DepthFunc depthFunc,
        boolean depthWrite,
        CullMode cull,
        boolean colorWrite) {

    /** Number of independently-appliable fields; used for savings accounting. */
    public static final int FIELD_COUNT = 7;

    public RenderState {
        if (shaderId < -1) throw new IllegalArgumentException("shaderId < -1: " + shaderId);
        if (textureId < -1) throw new IllegalArgumentException("textureId < -1: " + textureId);
        Objects.requireNonNull(blend, "blend");
        Objects.requireNonNull(depthFunc, "depthFunc");
        Objects.requireNonNull(cull, "cull");
    }

    /** Typical opaque 3D state: no blending, depth test+write, back-face cull. */
    public static RenderState opaque(int shaderId, int textureId) {
        return new RenderState(shaderId, textureId, BlendMode.OFF,
                DepthFunc.LEQUAL, true, CullMode.BACK, true);
    }

    /**
     * True only when draws in this state may be regrouped/reordered against
     * each other without changing the image (equal-depth/coplanar overlap
     * aside — see {@link DrawItem#ordered}): blending off, depth written, and
     * a nearer-wins depth function ({@code LESS}/{@code LEQUAL}). Anything
     * else is order-dependent: blending composites in submission order,
     * {@code depthWrite=false} makes the last overlapping fragment win
     * against pre-existing depth, and {@code ALWAYS/EQUAL/GEQUAL/GREATER/
     * NEVER} make the result depend on what was drawn before. The planner
     * routes such states through order-preserving coalescing even when the
     * item is (mis)labelled opaque.
     */
    public boolean orderIndependent() {
        return blend == BlendMode.OFF && depthWrite
                && (depthFunc == DepthFunc.LESS || depthFunc == DepthFunc.LEQUAL);
    }

    /** Typical transparent state: alpha blend, depth test, no depth write. */
    public static RenderState transparent(int shaderId, int textureId) {
        return new RenderState(shaderId, textureId, BlendMode.ALPHA,
                DepthFunc.LEQUAL, false, CullMode.NONE, true);
    }

    /**
     * Fields that differ between {@code previous} and this state, in a fixed
     * apply order (shader first so uniform locations are valid before use,
     * texture next, fixed-function state last). A {@code null} previous means
     * the current hardware state is unknown, so every field is returned.
     */
    public List<StateChange> diffFrom(RenderState previous) {
        if (previous == null) {
            return List.of(StateChange.values());
        }
        if (previous.equals(this)) {
            return List.of();
        }
        List<StateChange> out = new ArrayList<>(FIELD_COUNT);
        if (shaderId != previous.shaderId) out.add(StateChange.SHADER);
        if (textureId != previous.textureId) out.add(StateChange.TEXTURE);
        if (blend != previous.blend) out.add(StateChange.BLEND);
        if (depthFunc != previous.depthFunc) out.add(StateChange.DEPTH_FUNC);
        if (depthWrite != previous.depthWrite) out.add(StateChange.DEPTH_WRITE);
        if (cull != previous.cull) out.add(StateChange.CULL);
        if (colorWrite != previous.colorWrite) out.add(StateChange.COLOR_WRITE);
        return List.copyOf(out);
    }
}
