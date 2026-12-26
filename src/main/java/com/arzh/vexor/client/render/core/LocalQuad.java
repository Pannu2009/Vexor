package com.arzh.vexor.client.render.core;

import java.util.Arrays;

/**
 * One quad whose vertices are in MODEL-LOCAL coordinates only.
 *
 * <p>Coordinate rule: a LocalQuad never carries a section origin and its
 * coordinates are never offset by one. The origin is applied exactly once,
 * at draw/upload time, by {@code draw.SectionTransform}. This type enforces
 * the rule by construction: there is no origin field to add, and the
 * constructor rejects coordinates outside a generous local window, which is
 * what catches the classic bug of baking world/section coordinates into
 * model geometry (values explode or clamp far from the world origin).
 *
 * <p>Local window: a section spans 0..16 on each axis. Models may overhang
 * their block (fences, fluids, large plants), so allow two extra sections
 * of slack either side: -32..+48. Anything beyond that is treated as a
 * coordinate-space bug, not geometry.
 */
public final class LocalQuad {

    public static final float LOCAL_MIN = -32.0f;
    public static final float LOCAL_MAX = 48.0f;
    public static final int VERTICES = 4;
    public static final int FLOATS_PER_VERTEX = 3;

    /** 12 floats: x,y,z per vertex, model-local. Defensive-copied. */
    private final float[] positions;
    private final SurfaceKind surface;

    public LocalQuad(float[] positions, SurfaceKind surface) {
        if (positions == null || positions.length != VERTICES * FLOATS_PER_VERTEX) {
            throw new IllegalArgumentException(
                    "positions must be " + (VERTICES * FLOATS_PER_VERTEX) + " floats");
        }
        if (surface == null) {
            throw new IllegalArgumentException("surface must not be null");
        }
        for (float v : positions) {
            if (!Float.isFinite(v) || v < LOCAL_MIN || v > LOCAL_MAX) {
                throw new IllegalArgumentException(
                        "vertex coordinate " + v + " outside local window ["
                                + LOCAL_MIN + ", " + LOCAL_MAX
                                + "] — origin probably baked into model space");
            }
        }
        this.positions = positions.clone();
        this.surface = surface;
    }

    public SurfaceKind surface() {
        return surface;
    }

    public float x(int vertex) { return positions[vertex * 3]; }
    public float y(int vertex) { return positions[vertex * 3 + 1]; }
    public float z(int vertex) { return positions[vertex * 3 + 2]; }

    /** Copy of the 12 local position floats. Still origin-free. */
    public float[] positionsCopy() {
        return positions.clone();
    }

    /** Local-space centroid, for transparency depth keys. */
    public float[] centroid() {
        float cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < VERTICES; i++) {
            cx += x(i); cy += y(i); cz += z(i);
        }
        return new float[]{cx / VERTICES, cy / VERTICES, cz / VERTICES};
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof LocalQuad other
                && surface == other.surface
                && Arrays.equals(positions, other.positions);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(positions) + surface.hashCode();
    }

    @Override
    public String toString() {
        return "LocalQuad[" + surface + ", " + Arrays.toString(positions) + "]";
    }
}
