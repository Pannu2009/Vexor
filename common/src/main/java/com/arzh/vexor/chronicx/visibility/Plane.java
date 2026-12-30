package com.arzh.vexor.chronicx.visibility;

/**
 * A plane {@code a*x + b*y + c*z + d = 0} with a unit-length normal.
 *
 * <p>Sign convention used throughout this package: the kept (inside) half
 * space is where the signed distance is {@code >= 0}, i.e. the normal points
 * into the kept region. Frustum planes are stored that way.
 */
public record Plane(double a, double b, double c, double d) {

    public Plane {
        double length = Math.sqrt(a * a + b * b + c * c);
        if (!(length > 0.0) || !Double.isFinite(length)) {
            throw new IllegalArgumentException("plane normal must be non-zero and finite");
        }
        a /= length;
        b /= length;
        c /= length;
        d /= length;
    }

    public static Plane of(double a, double b, double c, double d) {
        return new Plane(a, b, c, d);
    }

    /** Signed distance; positive on the inside of the half space. */
    public double signedDistance(double x, double y, double z) {
        return a * x + b * y + c * z + d;
    }

    /**
     * True if any part of {@code box} lies in the kept half space.
     *
     * <p>Uses the p-vertex: the box corner farthest along the plane normal.
     * If even that corner is behind the plane, the whole box is behind it.
     * This is exact for an AABB against a single plane and O(1).
     */
    public boolean intersects(Aabb box) {
        double px = a >= 0.0 ? box.maxX() : box.minX();
        double py = b >= 0.0 ? box.maxY() : box.minY();
        double pz = c >= 0.0 ? box.maxZ() : box.minZ();
        return signedDistance(px, py, pz) >= 0.0;
    }

    /**
     * True if the whole box lies in the kept half space.
     *
     * <p>Uses the n-vertex: the corner farthest against the normal. If that
     * corner is inside, every corner is.
     */
    public boolean contains(Aabb box) {
        double nx = a >= 0.0 ? box.minX() : box.maxX();
        double ny = b >= 0.0 ? box.minY() : box.maxY();
        double nz = c >= 0.0 ? box.minZ() : box.maxZ();
        return signedDistance(nx, ny, nz) >= 0.0;
    }
}
