package com.arzh.chronicx.frapi;

import java.util.Arrays;
import java.util.Objects;

/**
 * One immutable textured quad: 4 vertices with position, UV, ARGB colour
 * and packed light, plus material, optional cull face and face normal.
 * Positions are section-local (spec section 7.2).
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own data type from ChronicX-SPEC.md sections 4.2-4.5. A
 * future adapter converts public Fabric Renderer API quads into this type
 * (see SPEC.md); no Fabric API code or layout is reproduced.
 *
 * <p>Packed light per vertex: {@code (skyLight << 4) | blockLight}, each
 * 0-15. Cull face: -1 for none, otherwise 0-5 in the order
 * down, up, north, south, west, east. If no normal is supplied it is
 * computed from the vertex positions; a degenerate (zero-area) quad gets
 * the documented fallback normal (0, 1, 0) instead of NaNs (spec 4.6).
 */
public final class QuadData {

    public static final int NO_CULL_FACE = -1;
    public static final int VERTICES = 4;

    private final float[] positions; // 4 * (x, y, z)
    private final float[] uvs;       // 4 * (u, v)
    private final int[] colors;      // 4 * ARGB
    private final int[] lights;      // 4 * packed light
    private final float[] normal;    // (x, y, z), unit length
    private final int cullFace;
    private final MaterialSpec material;

    private QuadData(Builder b) {
        for (int i = 0; i < VERTICES; i++) {
            if (!b.vertexSet[i]) {
                throw new IllegalStateException("vertex " + i + " was never set");
            }
        }
        this.positions = b.positions.clone();
        this.uvs = b.uvs.clone();
        this.colors = b.colors.clone();
        this.lights = b.lights.clone();
        this.cullFace = b.cullFace;
        this.material = Objects.requireNonNull(b.material, "material");
        this.normal = b.normalSet
                ? normalized(b.normal[0], b.normal[1], b.normal[2])
                : computeNormal(this.positions);
    }

    public static int packLight(int skyLight, int blockLight) {
        if (skyLight < 0 || skyLight > 15 || blockLight < 0 || blockLight > 15) {
            throw new IllegalArgumentException(
                    "light values must be 0-15, got sky=" + skyLight + " block=" + blockLight);
        }
        return (skyLight << 4) | blockLight;
    }

    public static int skyLight(int packed) { return (packed >> 4) & 0xF; }
    public static int blockLight(int packed) { return packed & 0xF; }

    private static float[] normalized(float x, float y, float z) {
        double len = Math.sqrt(x * x + y * y + z * z);
        if (len < 1e-9 || Double.isNaN(len) || Double.isInfinite(len)) {
            return new float[] {0f, 1f, 0f};
        }
        return new float[] {(float) (x / len), (float) (y / len), (float) (z / len)};
    }

    /** Normal from the quad diagonals: (v2-v0) x (v3-v1), normalised. */
    static float[] computeNormal(float[] p) {
        float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2];
        float bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
        return normalized(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx);
    }

    public float x(int vertex) { return positions[vertex * 3]; }
    public float y(int vertex) { return positions[vertex * 3 + 1]; }
    public float z(int vertex) { return positions[vertex * 3 + 2]; }
    public float u(int vertex) { return uvs[vertex * 2]; }
    public float v(int vertex) { return uvs[vertex * 2 + 1]; }
    public int color(int vertex) { return colors[vertex]; }
    public int light(int vertex) { return lights[vertex]; }
    public float normalX() { return normal[0]; }
    public float normalY() { return normal[1]; }
    public float normalZ() { return normal[2]; }
    public int cullFace() { return cullFace; }
    public MaterialSpec material() { return material; }
    public BlendMode blendMode() { return material.blendMode(); }

    /** Mean of the four vertex positions; used for translucent ordering. */
    public float[] centroid() {
        float cx = 0f, cy = 0f, cz = 0f;
        for (int i = 0; i < VERTICES; i++) {
            cx += x(i); cy += y(i); cz += z(i);
        }
        return new float[] {cx / VERTICES, cy / VERTICES, cz / VERTICES};
    }

    /** Squared distance from a point to the centroid (sort key, no sqrt). */
    public double centroidDistanceSq(double px, double py, double pz) {
        float[] c = centroid();
        double dx = c[0] - px, dy = c[1] - py, dz = c[2] - pz;
        return dx * dx + dy * dy + dz * dz;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof QuadData)) return false;
        QuadData q = (QuadData) o;
        return cullFace == q.cullFace && material.equals(q.material)
                && Arrays.equals(positions, q.positions)
                && Arrays.equals(uvs, q.uvs)
                && Arrays.equals(colors, q.colors)
                && Arrays.equals(lights, q.lights)
                && Arrays.equals(normal, q.normal);
    }

    @Override
    public int hashCode() {
        int h = Objects.hash(cullFace, material);
        h = 31 * h + Arrays.hashCode(positions);
        h = 31 * h + Arrays.hashCode(uvs);
        h = 31 * h + Arrays.hashCode(colors);
        h = 31 * h + Arrays.hashCode(lights);
        h = 31 * h + Arrays.hashCode(normal);
        return h;
    }

    public static final class Builder {
        private final float[] positions = new float[VERTICES * 3];
        private final float[] uvs = new float[VERTICES * 2];
        private final int[] colors = new int[VERTICES];
        private final int[] lights = new int[VERTICES];
        private final boolean[] vertexSet = new boolean[VERTICES];
        private final float[] normal = new float[3];
        private boolean normalSet = false;
        private int cullFace = NO_CULL_FACE;
        private MaterialSpec material = MaterialSpec.DEFAULT;

        public Builder vertex(int i, float x, float y, float z,
                              float u, float v, int argb, int packedLight) {
            if (i < 0 || i >= VERTICES) {
                throw new IllegalArgumentException("vertex index " + i + " out of 0-3");
            }
            requireFinite("x", x); requireFinite("y", y); requireFinite("z", z);
            requireFinite("u", u); requireFinite("v", v);
            if (packedLight < 0 || packedLight > 0xFF) {
                throw new IllegalArgumentException(
                        "packedLight must be 0-255, got " + packedLight);
            }
            positions[i * 3] = x; positions[i * 3 + 1] = y; positions[i * 3 + 2] = z;
            uvs[i * 2] = u; uvs[i * 2 + 1] = v;
            colors[i] = argb;
            lights[i] = packedLight;
            vertexSet[i] = true;
            return this;
        }

        private static void requireFinite(String name, float value) {
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                throw new IllegalArgumentException(name + " must be finite, got " + value);
            }
        }

        public Builder cullFace(int face) {
            if (face < NO_CULL_FACE || face > 5) {
                throw new IllegalArgumentException("cullFace must be -1..5, got " + face);
            }
            this.cullFace = face;
            return this;
        }

        public Builder material(MaterialSpec material) {
            this.material = Objects.requireNonNull(material, "material");
            return this;
        }

        public Builder normal(float x, float y, float z) {
            requireFinite("normalX", x);
            requireFinite("normalY", y);
            requireFinite("normalZ", z);
            normal[0] = x; normal[1] = y; normal[2] = z;
            normalSet = true;
            return this;
        }

        public QuadData build() { return new QuadData(this); }
    }
}
