package com.arzh.vexor.client.render.model;

import java.util.Arrays;
import java.util.Objects;

/**
 * One immutable block-local quad handed to a {@link QuadSink}.
 *
 * <p>Positions are block-local (unit cube = 0..1). The accepted range is
 * {@value #MIN_LOCAL}..{@value #MAX_LOCAL} per axis: models may legitimately
 * overhang their block, but a coordinate beyond one full block of overhang
 * is treated as a data error and rejected here, at emission time, rather
 * than corrupting a section mesh later. No section or world origin is ever
 * stored on a draft.
 *
 * <p>Immutability is deliberate: drafts can be cached per model and shared
 * across sections and worker threads without copying.
 */
public final class QuadDraft implements QuadView {

    public static final float MIN_LOCAL = -1.0f;
    public static final float MAX_LOCAL = 2.0f;

    private final float[] positions; // 4 corners * xyz
    private final float[] uvs;       // 4 corners * uv
    private final int[] argb;        // 4 corners
    private final int[] light;       // 4 corners, block | sky << 8
    private final float normalX;
    private final float normalY;
    private final float normalZ;
    private final SurfacePaint paint;

    private QuadDraft(float[] positions, float[] uvs, int[] argb, int[] light,
                      float normalX, float normalY, float normalZ, SurfacePaint paint) {
        this.positions = positions;
        this.uvs = uvs;
        this.argb = argb;
        this.light = light;
        this.normalX = normalX;
        this.normalY = normalY;
        this.normalZ = normalZ;
        this.paint = paint;
    }

    public static DraftBuilder builder(SurfacePaint paint) {
        return new DraftBuilder(paint);
    }

    @Override
    public float x(int corner) {
        return positions[cornerIndex(corner) * 3];
    }

    @Override
    public float y(int corner) {
        return positions[cornerIndex(corner) * 3 + 1];
    }

    @Override
    public float z(int corner) {
        return positions[cornerIndex(corner) * 3 + 2];
    }

    @Override
    public float u(int corner) {
        return uvs[cornerIndex(corner) * 2];
    }

    @Override
    public float v(int corner) {
        return uvs[cornerIndex(corner) * 2 + 1];
    }

    @Override
    public int argb(int corner) {
        return argb[cornerIndex(corner)];
    }

    @Override
    public int light(int corner) {
        return light[cornerIndex(corner)];
    }

    @Override
    public float normalX() {
        return normalX;
    }

    @Override
    public float normalY() {
        return normalY;
    }

    @Override
    public float normalZ() {
        return normalZ;
    }

    @Override
    public SurfacePaint paint() {
        return paint;
    }

    /** Copy of this draft with a different paint; geometry is shared safely. */
    public QuadDraft withPaint(SurfacePaint newPaint) {
        Objects.requireNonNull(newPaint, "newPaint");
        return new QuadDraft(positions, uvs, argb, light,
                normalX, normalY, normalZ, newPaint);
    }

    /** Package-private raw access for transforms; callers must not mutate. */
    float[] positionsRaw() {
        return positions;
    }

    float[] uvsRaw() {
        return uvs;
    }

    int[] argbRaw() {
        return argb;
    }

    int[] lightRaw() {
        return light;
    }

    private static int cornerIndex(int corner) {
        if (corner < 0 || corner >= CORNERS) {
            throw new IndexOutOfBoundsException("corner " + corner);
        }
        return corner;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof QuadDraft that)) {
            return false;
        }
        return Arrays.equals(positions, that.positions)
                && Arrays.equals(uvs, that.uvs)
                && Arrays.equals(argb, that.argb)
                && Arrays.equals(light, that.light)
                && Float.compare(normalX, that.normalX) == 0
                && Float.compare(normalY, that.normalY) == 0
                && Float.compare(normalZ, that.normalZ) == 0
                && paint.equals(that.paint);
    }

    @Override
    public int hashCode() {
        int result = paint.hashCode();
        result = 31 * result + Arrays.hashCode(positions);
        result = 31 * result + Arrays.hashCode(uvs);
        result = 31 * result + Arrays.hashCode(argb);
        result = 31 * result + Arrays.hashCode(light);
        result = 31 * result + Float.hashCode(normalX);
        result = 31 * result + Float.hashCode(normalY);
        result = 31 * result + Float.hashCode(normalZ);
        return result;
    }

    /** Collects four corners, then validates and freezes them. */
    public static final class DraftBuilder {
        private final SurfacePaint paint;
        private final float[] positions = new float[CORNERS * 3];
        private final float[] uvs = new float[CORNERS * 2];
        private final int[] argb = new int[CORNERS];
        private final int[] light = new int[CORNERS];
        private final boolean[] cornerSet = new boolean[CORNERS];
        private float normalX;
        private float normalY = 1.0f;
        private float normalZ;
        private boolean normalSet;

        private DraftBuilder(SurfacePaint paint) {
            this.paint = Objects.requireNonNull(paint, "paint");
            Arrays.fill(argb, 0xFFFFFFFF);
        }

        /**
         * Sets one corner. Light levels are Minecraft's 0..15 range for
         * both block light and sky light.
         */
        public DraftBuilder corner(int corner, float x, float y, float z,
                              float u, float v, int argbColour,
                              int blockLight, int skyLight) {
            cornerIndex(corner);
            checkLocal("x", x);
            checkLocal("y", y);
            checkLocal("z", z);
            checkFinite("u", u);
            checkFinite("v", v);
            checkLight("blockLight", blockLight);
            checkLight("skyLight", skyLight);
            positions[corner * 3] = x;
            positions[corner * 3 + 1] = y;
            positions[corner * 3 + 2] = z;
            uvs[corner * 2] = u;
            uvs[corner * 2 + 1] = v;
            argb[corner] = argbColour;
            light[corner] = blockLight | (skyLight << 8);
            cornerSet[corner] = true;
            return this;
        }

        /** Sets the face normal; it is normalised at build time. */
        public DraftBuilder normal(float nx, float ny, float nz) {
            checkFinite("normalX", nx);
            checkFinite("normalY", ny);
            checkFinite("normalZ", nz);
            if (nx == 0.0f && ny == 0.0f && nz == 0.0f) {
                throw new IllegalArgumentException("normal must not be zero length");
            }
            normalX = nx;
            normalY = ny;
            normalZ = nz;
            normalSet = true;
            return this;
        }

        public QuadDraft build() {
            for (int corner = 0; corner < CORNERS; corner++) {
                if (!cornerSet[corner]) {
                    throw new IllegalStateException("corner " + corner + " was never set");
                }
            }
            float nx = normalX;
            float ny = normalY;
            float nz = normalZ;
            if (!normalSet) {
                // Derive from winding: (c1 - c0) x (c3 - c0).
                float ax = positions[3] - positions[0];
                float ay = positions[4] - positions[1];
                float az = positions[5] - positions[2];
                float bx = positions[9] - positions[0];
                float by = positions[10] - positions[1];
                float bz = positions[11] - positions[2];
                nx = ay * bz - az * by;
                ny = az * bx - ax * bz;
                nz = ax * by - ay * bx;
                if (nx == 0.0f && ny == 0.0f && nz == 0.0f) {
                    throw new IllegalStateException(
                            "degenerate quad: corners give a zero-length normal");
                }
            }
            double length = Math.sqrt((double) nx * nx + (double) ny * ny + (double) nz * nz);
            return new QuadDraft(
                    positions.clone(), uvs.clone(), argb.clone(), light.clone(),
                    (float) (nx / length), (float) (ny / length), (float) (nz / length),
                    paint);
        }

        private static void checkLocal(String name, float value) {
            checkFinite(name, value);
            if (value < MIN_LOCAL || value > MAX_LOCAL) {
                throw new IllegalArgumentException(name + " outside block-local range "
                        + MIN_LOCAL + ".." + MAX_LOCAL + ": " + value);
            }
        }

        private static void checkFinite(String name, float value) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException(name + " must be finite: " + value);
            }
        }

        private static void checkLight(String name, int value) {
            if (value < 0 || value > 15) {
                throw new IllegalArgumentException(name + " must be 0..15: " + value);
            }
        }
    }
}
