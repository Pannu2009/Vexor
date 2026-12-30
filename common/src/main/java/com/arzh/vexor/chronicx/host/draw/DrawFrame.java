package com.arzh.vexor.chronicx.host.draw;

import com.arzh.vexor.chronicx.sink.FrameParams;

import java.util.Arrays;

/**
 * Plain per-frame draw values supplied by the host (Lane B, own code,
 * 2026-12-28), converted to the sink lane's {@link FrameParams} by
 * {@link #toFrameParams()}. Keeping a host-side copy means the NeoForge
 * adapter builds one of these from its matrices/camera/atlas and never has
 * to import sink or GL types.
 *
 * <p>Coordinate contract (same as {@link FrameParams}): the
 * model-view-projection matrix is column-major and camera-relative —
 * projection * model-view with no world-space camera translation baked in.
 * {@code cameraX/Y/Z} are world coordinates, used only to compute each
 * section's camera-relative offset on the CPU in double precision.
 *
 * <p>An atlas texture handle of 0 is allowed here and means "no atlas this
 * frame"; the sink then refuses to draw and vanilla takes the layer. That
 * is a runtime state, not a programming error, so it is not rejected at
 * build time. Structurally invalid values (wrong matrix length, texture
 * unit out of range, non-finite camera/fog) are rejected.
 */
public final class DrawFrame {

    private final float[] modelViewProjection;
    private final double cameraX, cameraY, cameraZ;
    private final int atlasTexture;
    private final int atlasTextureUnit;
    private final float alphaCutoff, ambient, skyBrightness;
    private final float fogR, fogG, fogB, fogStart, fogEnd;
    private final double maxDrawDistance;

    private DrawFrame(Builder b) {
        this.modelViewProjection = b.mvp.clone();
        this.cameraX = b.cx;
        this.cameraY = b.cy;
        this.cameraZ = b.cz;
        this.atlasTexture = b.atlas;
        this.atlasTextureUnit = b.unit;
        this.alphaCutoff = b.cutoff;
        this.ambient = b.ambient;
        this.skyBrightness = b.sky;
        this.fogR = b.fr;
        this.fogG = b.fg;
        this.fogB = b.fb;
        this.fogStart = b.fs;
        this.fogEnd = b.fe;
        this.maxDrawDistance = b.maxDist;
    }

    public float[] modelViewProjection() { return modelViewProjection.clone(); }
    public double cameraX() { return cameraX; }
    public double cameraY() { return cameraY; }
    public double cameraZ() { return cameraZ; }
    public int atlasTexture() { return atlasTexture; }
    public int atlasTextureUnit() { return atlasTextureUnit; }
    /** Max camera-to-section distance in blocks; <=0 = no distance cull. */
    public double maxDrawDistance() { return maxDrawDistance; }

    /** True when this frame carries everything a draw needs. */
    public boolean drawable() {
        return atlasTexture > 0;
    }

    /** Convert to the sink lane's frame type. Never shares the matrix array. */
    public FrameParams toFrameParams() {
        return new FrameParams.Builder()
                .mvp(modelViewProjection)
                .camera(cameraX, cameraY, cameraZ)
                .atlas(atlasTexture, atlasTextureUnit)
                .alphaCutoff(alphaCutoff)
                .ambient(ambient)
                .skyBrightness(skyBrightness)
                .fog(fogR, fogG, fogB, fogStart, fogEnd)
                .maxDrawDistance(maxDrawDistance)
                .build();
    }

    public static final class Builder {
        private float[] mvp;
        private double cx, cy, cz;
        private int atlas, unit;
        private float cutoff = 0.5f, ambient = 0.08f, sky = 1f;
        private float fr = 0.7f, fg = 0.8f, fb = 0.9f, fs = 96f, fe = 160f;
        private double maxDist = 0;

        /** Column-major, camera-relative, exactly 16 floats. */
        public Builder mvp(float[] v) { mvp = v; return this; }

        /** World-space camera position. */
        public Builder camera(double x, double y, double z) { cx = x; cy = y; cz = z; return this; }

        /** GL atlas handle (0 = none this frame) and texture unit 0..31. */
        public Builder atlas(int texture, int unit) { atlas = texture; this.unit = unit; return this; }

        public Builder alphaCutoff(float v) { cutoff = v; return this; }
        public Builder ambient(float v) { ambient = v; return this; }
        public Builder skyBrightness(float v) { sky = v; return this; }

        public Builder fog(float r, float g, float b, float start, float end) {
            fr = r; fg = g; fb = b; fs = start; fe = end;
            return this;
        }

        /** Distance cull radius in blocks; <=0 disables it. */
        public Builder maxDrawDistance(double v) { maxDist = v; return this; }

        public DrawFrame build() {
            if (mvp == null || mvp.length != 16) {
                throw new IllegalArgumentException("mvp must be float[16]");
            }
            for (float v : mvp) {
                if (!Float.isFinite(v)) {
                    throw new IllegalArgumentException("mvp contains a non-finite value");
                }
            }
            if (!Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(cz)) {
                throw new IllegalArgumentException("camera position must be finite");
            }
            if (unit < 0 || unit > 31) {
                throw new IllegalArgumentException("texture unit " + unit);
            }
            if (atlas < 0) {
                throw new IllegalArgumentException("atlas texture handle " + atlas);
            }
            if (!Float.isFinite(cutoff) || !Float.isFinite(ambient) || !Float.isFinite(sky)
                    || !Float.isFinite(fr) || !Float.isFinite(fg) || !Float.isFinite(fb)
                    || !Float.isFinite(fs) || !Float.isFinite(fe)) {
                throw new IllegalArgumentException("lighting/fog values must be finite");
            }
            if (fe < fs) {
                throw new IllegalArgumentException("fog end " + fe + " before fog start " + fs);
            }
            return new DrawFrame(this);
        }
    }

    @Override
    public String toString() {
        return "DrawFrame{cam=" + cameraX + "," + cameraY + "," + cameraZ
                + " atlas=" + atlasTexture + "@" + atlasTextureUnit
                + " mvp=" + Arrays.toString(modelViewProjection) + "}";
    }
}
