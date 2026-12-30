package com.arzh.vexor.chronicx.visibility;

import java.util.Objects;

/**
 * A view frustum as six inward-facing planes (left, right, bottom, top,
 * near, far), tested against AABBs with the p-vertex / n-vertex method.
 *
 * <p>Clean-room notes: plane extraction from a view-projection matrix is the
 * standard textbook method (Gribb &amp; Hartmann, 2001): each clip-space
 * inequality {@code -w <= x,y,z <= w} becomes one world-space plane by adding
 * or subtracting a matrix row from the fourth row. The AABB test is the
 * standard corner-selection test described in {@link Plane}.
 *
 * <p>A box that straddles a frustum edge or corner can be reported
 * {@link Intersection#INTERSECTING} even if it is geometrically outside the
 * frustum volume (the six half spaces are a conservative approximation near
 * edges). It is never reported outside when part of it is actually visible,
 * which is the direction that matters for culling: false positives only cost
 * a draw, false negatives would delete geometry.
 */
public final class Frustum {

    public enum Intersection {
        /** Entirely outside at least one plane: safe to cull. */
        OUTSIDE,
        /** Crosses at least one plane, outside none: draw, children may cull. */
        INTERSECTING,
        /** Entirely inside every plane: draw, children need no frustum test. */
        INSIDE
    }

    private final Plane[] planes;

    private Frustum(Plane[] planes) {
        this.planes = planes;
    }

    /** Frustum from six planes whose normals point into the kept volume. */
    public static Frustum ofPlanes(Plane left, Plane right, Plane bottom,
                                   Plane top, Plane near, Plane far) {
        return new Frustum(new Plane[]{
                Objects.requireNonNull(left, "left"),
                Objects.requireNonNull(right, "right"),
                Objects.requireNonNull(bottom, "bottom"),
                Objects.requireNonNull(top, "top"),
                Objects.requireNonNull(near, "near"),
                Objects.requireNonNull(far, "far")});
    }

    /**
     * Axis-aligned box frustum (orthographic volume), handy for shadow
     * cameras, tests, and as a cheap stand-in while a real matrix is absent.
     */
    public static Frustum box(Aabb bounds) {
        Objects.requireNonNull(bounds, "bounds");
        return ofPlanes(
                Plane.of(1, 0, 0, -bounds.minX()),
                Plane.of(-1, 0, 0, bounds.maxX()),
                Plane.of(0, 1, 0, -bounds.minY()),
                Plane.of(0, -1, 0, bounds.maxY()),
                Plane.of(0, 0, 1, -bounds.minZ()),
                Plane.of(0, 0, -1, bounds.maxZ()));
    }

    /**
     * Extracts the frustum from a column-major 4x4 view-projection matrix
     * (OpenGL clip convention, {@code -w <= x,y,z <= w}), as stored by most
     * Java math libraries: element {@code m[col * 4 + row]}.
     */
    public static Frustum fromViewProjection(double[] m) {
        Objects.requireNonNull(m, "m");
        if (m.length < 16) {
            throw new IllegalArgumentException("matrix needs 16 elements, got " + m.length);
        }
        // Row r of the matrix is (m[r], m[4 + r], m[8 + r], m[12 + r]).
        // Left:   x + w >= 0  -> row3 + row0
        // Right:  w - x >= 0  -> row3 - row0
        // Bottom: y + w >= 0  -> row3 + row1
        // Top:    w - y >= 0  -> row3 - row1
        // Near:   z + w >= 0  -> row3 + row2
        // Far:    w - z >= 0  -> row3 - row2
        return new Frustum(new Plane[]{
                rowSum(m, 3, 0, +1),
                rowSum(m, 3, 0, -1),
                rowSum(m, 3, 1, +1),
                rowSum(m, 3, 1, -1),
                rowSum(m, 3, 2, +1),
                rowSum(m, 3, 2, -1)});
    }

    private static Plane rowSum(double[] m, int baseRow, int otherRow, int sign) {
        return Plane.of(
                m[baseRow] + sign * m[otherRow],
                m[4 + baseRow] + sign * m[4 + otherRow],
                m[8 + baseRow] + sign * m[8 + otherRow],
                m[12 + baseRow] + sign * m[12 + otherRow]);
    }

    /** Plane by index: 0 left, 1 right, 2 bottom, 3 top, 4 near, 5 far. */
    public Plane plane(int index) {
        return planes[index];
    }

    public Intersection test(Aabb box) {
        Objects.requireNonNull(box, "box");
        boolean fullyInside = true;
        for (Plane plane : planes) {
            if (!plane.intersects(box)) {
                return Intersection.OUTSIDE;
            }
            if (fullyInside && !plane.contains(box)) {
                fullyInside = false;
            }
        }
        return fullyInside ? Intersection.INSIDE : Intersection.INTERSECTING;
    }

    /** True unless the box is provably outside: the culling decision. */
    public boolean isVisible(Aabb box) {
        Objects.requireNonNull(box, "box");
        for (Plane plane : planes) {
            if (!plane.intersects(box)) {
                return false;
            }
        }
        return true;
    }

    public boolean containsPoint(double x, double y, double z) {
        for (Plane plane : planes) {
            if (plane.signedDistance(x, y, z) < 0.0) {
                return false;
            }
        }
        return true;
    }
}
