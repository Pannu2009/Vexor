package com.arzh.vexor.client.render.model;

import java.util.Objects;

/**
 * UV transforms over immutable drafts. Every operation returns a new draft;
 * the input is never modified. Geometry, colour, light, normal, and paint
 * are carried over unchanged — only texture coordinates move.
 *
 * <p>Transforms act in sprite space, where U runs left-to-right and V runs
 * top-to-bottom across the sprite, both nominally 0..1. Rotation is about
 * the sprite centre (0.5, 0.5), so coordinates outside 0..1 rotate
 * consistently instead of being clamped.
 */
public final class QuadTransforms {

    private QuadTransforms() {
    }

    /**
     * Rotates UVs by {@code quarterTurns} * 90 degrees clockwise as seen
     * looking at the sprite (U right, V down). Negative values rotate
     * counter-clockwise; any integer is accepted and reduced mod 4.
     *
     * <p>One clockwise turn maps (u, v) to (1 - v, u) in sprite space with
     * V pointing down: the top edge (v = 0) becomes the right edge (u = 1).
     */
    public static QuadDraft rotateUv(QuadDraft quad, int quarterTurns) {
        Objects.requireNonNull(quad, "quad");
        int turns = Math.floorMod(quarterTurns, 4);
        if (turns == 0) {
            return quad;
        }
        float[] uvs = quad.uvsRaw().clone();
        for (int corner = 0; corner < QuadView.CORNERS; corner++) {
            float u = uvs[corner * 2];
            float v = uvs[corner * 2 + 1];
            float rotatedU;
            float rotatedV;
            switch (turns) {
                case 1 -> {
                    rotatedU = 1.0f - v;
                    rotatedV = u;
                }
                case 2 -> {
                    rotatedU = 1.0f - u;
                    rotatedV = 1.0f - v;
                }
                default -> { // 3 clockwise turns = 1 counter-clockwise
                    rotatedU = v;
                    rotatedV = 1.0f - u;
                }
            }
            uvs[corner * 2] = rotatedU;
            uvs[corner * 2 + 1] = rotatedV;
        }
        return rebuild(quad, uvs);
    }

    /** Mirrors UVs left-to-right: (u, v) becomes (1 - u, v). */
    public static QuadDraft flipUvHorizontal(QuadDraft quad) {
        Objects.requireNonNull(quad, "quad");
        float[] uvs = quad.uvsRaw().clone();
        for (int corner = 0; corner < QuadView.CORNERS; corner++) {
            uvs[corner * 2] = 1.0f - uvs[corner * 2];
        }
        return rebuild(quad, uvs);
    }

    /** Mirrors UVs top-to-bottom: (u, v) becomes (u, 1 - v). */
    public static QuadDraft flipUvVertical(QuadDraft quad) {
        Objects.requireNonNull(quad, "quad");
        float[] uvs = quad.uvsRaw().clone();
        for (int corner = 0; corner < QuadView.CORNERS; corner++) {
            uvs[corner * 2 + 1] = 1.0f - uvs[corner * 2 + 1];
        }
        return rebuild(quad, uvs);
    }

    private static QuadDraft rebuild(QuadDraft quad, float[] uvs) {
        QuadDraft.DraftBuilder builder = QuadDraft.builder(quad.paint())
                .normal(quad.normalX(), quad.normalY(), quad.normalZ());
        for (int corner = 0; corner < QuadView.CORNERS; corner++) {
            int light = quad.light(corner);
            builder.corner(corner,
                    quad.x(corner), quad.y(corner), quad.z(corner),
                    uvs[corner * 2], uvs[corner * 2 + 1],
                    quad.argb(corner),
                    light & 0xFF, (light >>> 8) & 0xFF);
        }
        return builder.build();
    }
}
