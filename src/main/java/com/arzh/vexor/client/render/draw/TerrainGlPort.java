package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.SurfaceKind;

/**
 * The seam between the pure draw loop and OpenGL. {@link TerrainDrawLoop}
 * drives this interface; the LWJGL implementation lives in {@code draw.gl}.
 * A fake implementation records calls for unit tests — no GL context needed
 * to verify pass ordering, per-section origin uniforms, or fail-open.
 *
 * <p>Contract per frame: {@link #beginFrame} once, then for each surface
 * kind present {@link #beginPass} followed by {@link #drawSection} per
 * entry of that kind, then {@link #endFrame} once — including after a
 * failure mid-frame, so the implementation can restore caller GL state.
 * Implementations throw {@link GlDrawException} on GL failure; the loop
 * catches, trips the failure gate, and falls back.
 */
public interface TerrainGlPort {

    /** Binds program/VAO/atlas, sets frame uniforms, saves caller state. */
    void beginFrame(FrameState frame);

    /** Sets blend/depth/alpha-cutoff state for one surface-kind pass. */
    void beginPass(SurfaceKind kind, FrameState frame);

    /**
     * Draws one section entry. {@code originMinusCamera} is the section
     * origin relative to the camera (blocks), computed by
     * {@link SectionTransform} — the implementation sets it as the origin
     * uniform exactly once for this section, then issues the indexed draw.
     * Vertices in the buffer stay model-local; no origin is baked in.
     */
    void drawSection(DrawBatch.DrawEntry entry, float[] originMinusCamera);

    /** Restores caller GL state saved by {@link #beginFrame}. */
    void endFrame();
}
