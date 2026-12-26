package com.arzh.vexor.client.render.draw;

import java.util.Objects;

/**
 * Per-vertex appearance data paired with a {@code core.LocalQuad} at encode
 * time. Kept separate from the quad because positions/surface are geometry
 * (bake's concern) while paint is presentation (draw's concern).
 *
 * <p>Per vertex i (0..3): uvs[2i], uvs[2i+1] are atlas coordinates;
 * colours[i] packs R,G,B,A bytes with R in the lowest byte.
 * Light levels are Minecraft's 0..15 game-rule range, one pair per quad
 * (flat lighting per face; per-vertex light is a possible future flag).
 */
public record QuadPaint(
        float[] uvs,
        int[] colours,
        int blockLight,
        int skyLight,
        float normalX,
        float normalY,
        float normalZ,
        int materialIndex,
        int flags) {

    /** Flag bit: quad should not be back-face culled (two-sided surface). */
    public static final int FLAG_TWO_SIDED = 1;
    /** Flag bit: emissive — shader ignores light levels for this quad. */
    public static final int FLAG_EMISSIVE = 1 << 1;
    /** Flag bit: vertex colours already include directional shading. */
    public static final int FLAG_PRESHADED = 1 << 2;

    public QuadPaint {
        Objects.requireNonNull(uvs, "uvs");
        Objects.requireNonNull(colours, "colours");
        if (uvs.length != 8) {
            throw new IllegalArgumentException("uvs must hold 4 uv pairs");
        }
        if (colours.length != 4) {
            throw new IllegalArgumentException("colours must hold 4 packed colours");
        }
        if (blockLight < 0 || blockLight > 15 || skyLight < 0 || skyLight > 15) {
            throw new IllegalArgumentException("light levels must be 0..15");
        }
        if (materialIndex < 0 || materialIndex > 255) {
            throw new IllegalArgumentException("materialIndex must fit in u8");
        }
        if (flags < 0 || flags > 0xFFFF) {
            throw new IllegalArgumentException("flags must fit in u16");
        }
        float len2 = normalX * normalX + normalY * normalY + normalZ * normalZ;
        if (!Float.isFinite(len2) || len2 < 1e-6f) {
            throw new IllegalArgumentException("normal must be a non-zero finite vector");
        }
        uvs = uvs.clone();
        colours = colours.clone();
    }

    /** Packs r,g,b,a bytes (each 0..255) with R in the lowest byte. */
    public static int packColour(int r, int g, int b, int a) {
        return (r & 0xFF) | ((g & 0xFF) << 8) | ((b & 0xFF) << 16) | ((a & 0xFF) << 24);
    }
}
