package com.arzh.vexor.client.render.textbatch;

/**
 * One glyph (or HUD/sign quad) ready to draw, in caller coordinate space.
 *
 * <p>The batcher never transforms these coordinates; screen-space HUD text
 * and sign-local text both pass through verbatim. Corners are stored in
 * submission winding (x0,y0) (x1,y0) (x1,y1) (x0,y1) conceptually, but all
 * eight values are carried explicitly so rotated/sheared glyphs work.
 *
 * @param atlasId     caller-owned texture atlas identifier; a change flushes
 * @param stateKey    opaque caller render-state key; a change flushes
 * @param argb        packed alpha/red/green/blue colour
 * @param lightLevel  Minecraft light level, 0..15
 */
public record GlyphQuad(
        int atlasId,
        int stateKey,
        float x0, float y0, float x1, float y1,
        float x2, float y2, float x3, float y3,
        float u0, float v0, float u1, float v1,
        int argb,
        int lightLevel) {

    public GlyphQuad {
        if (lightLevel < 0 || lightLevel > 15) {
            throw new IllegalArgumentException("lightLevel must be 0..15, got " + lightLevel);
        }
        if (!Float.isFinite(x0 + y0 + x1 + y1 + x2 + y2 + x3 + y3 + u0 + v0 + u1 + v1)) {
            throw new IllegalArgumentException("glyph coordinates must be finite");
        }
    }

    /** Axis-aligned convenience constructor (the common HUD/sign case). */
    public static GlyphQuad axisAligned(int atlasId, int stateKey,
                                        float left, float top, float right, float bottom,
                                        float u0, float v0, float u1, float v1,
                                        int argb, int lightLevel) {
        return new GlyphQuad(atlasId, stateKey,
                left, top, right, top, right, bottom, left, bottom,
                u0, v0, u1, v1, argb, lightLevel);
    }
}
