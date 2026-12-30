package com.arzh.vexor.chronicx.visibility;

/**
 * Immutable axis-aligned bounding box in world coordinates.
 *
 * <p>Bounds are inclusive. A degenerate box (min == max on an axis) is legal
 * and behaves like a flat plane / line / point for intersection tests.
 */
public record Aabb(double minX, double minY, double minZ,
                   double maxX, double maxY, double maxZ) {

    public Aabb {
        if (!(minX <= maxX) || !(minY <= maxY) || !(minZ <= maxZ)) {
            throw new IllegalArgumentException(
                    "min must be <= max on every axis: ["
                            + minX + "," + minY + "," + minZ + "] .. ["
                            + maxX + "," + maxY + "," + maxZ + "]");
        }
    }

    public static Aabb of(double minX, double minY, double minZ,
                          double maxX, double maxY, double maxZ) {
        return new Aabb(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /** Box covering one cubic section of edge {@code size} at section coords. */
    public static Aabb ofSection(SectionPos pos, double size) {
        if (!(size > 0.0)) {
            throw new IllegalArgumentException("section size must be > 0: " + size);
        }
        double x = pos.x() * size;
        double y = pos.y() * size;
        double z = pos.z() * size;
        return new Aabb(x, y, z, x + size, y + size, z + size);
    }

    public double centerX() {
        return (minX + maxX) * 0.5;
    }

    public double centerY() {
        return (minY + maxY) * 0.5;
    }

    public double centerZ() {
        return (minZ + maxZ) * 0.5;
    }

    public boolean contains(double x, double y, double z) {
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    public boolean intersects(Aabb other) {
        return minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /** This box grown by {@code amount} on every side (negative shrinks). */
    public Aabb expanded(double amount) {
        return new Aabb(minX - amount, minY - amount, minZ - amount,
                maxX + amount, maxY + amount, maxZ + amount);
    }

    /** Squared distance from a point to the closest point of this box (0 inside). */
    public double distanceSquaredTo(double x, double y, double z) {
        double dx = x < minX ? minX - x : (x > maxX ? x - maxX : 0.0);
        double dy = y < minY ? minY - y : (y > maxY ? y - maxY : 0.0);
        double dz = z < minZ ? minZ - z : (z > maxZ ? z - maxZ : 0.0);
        return dx * dx + dy * dy + dz * dz;
    }
}
