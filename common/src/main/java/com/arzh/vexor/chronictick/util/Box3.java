package com.arzh.vexor.chronictick.util;

import java.util.OptionalDouble;

/**
 * Immutable axis-aligned box in double coordinates (spec sections 5.2,
 * 5.3, 6.3). Corner order is normalised on construction, so a box built
 * from reversed corners is the same box. {@link #EMPTY} is the single
 * inverted instance and intersects/contains nothing.
 *
 * <p>Two overlap flavours are kept distinct on purpose:
 * {@link #intersects} requires positive-volume overlap (touching faces
 * do not count, matching collision semantics), while
 * {@link #touchesOrIntersects} and {@link #containsPoint} are inclusive
 * of faces (matching spatial-query semantics, spec section 5.3).
 */
public final class Box3 {

    public static final Box3 EMPTY = new Box3(0, 0, 0, 0, 0, 0, true);
    public static final Box3 UNIT_CUBE = new Box3(0, 0, 0, 1, 1, 1);

    public final double minX;
    public final double minY;
    public final double minZ;
    public final double maxX;
    public final double maxY;
    public final double maxZ;
    private final boolean empty;

    public Box3(double x1, double y1, double z1, double x2, double y2, double z2) {
        this(x1, y1, z1, x2, y2, z2, false);
    }

    private Box3(double x1, double y1, double z1, double x2, double y2, double z2, boolean empty) {
        this.minX = Math.min(x1, x2);
        this.minY = Math.min(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxY = Math.max(y1, y2);
        this.maxZ = Math.max(z1, z2);
        this.empty = empty;
    }

    public static Box3 ofSize(double minX, double minY, double minZ,
                              double sizeX, double sizeY, double sizeZ) {
        return new Box3(minX, minY, minZ, minX + sizeX, minY + sizeY, minZ + sizeZ);
    }

    public static Box3 around(double cx, double cy, double cz,
                              double halfX, double halfY, double halfZ) {
        return new Box3(cx - halfX, cy - halfY, cz - halfZ, cx + halfX, cy + halfY, cz + halfZ);
    }

    public boolean isEmpty() {
        return empty || minX >= maxX || minY >= maxY || minZ >= maxZ;
    }

    public double sizeX() {
        return maxX - minX;
    }

    public double sizeY() {
        return maxY - minY;
    }

    public double sizeZ() {
        return maxZ - minZ;
    }

    public double volume() {
        return isEmpty() ? 0.0 : sizeX() * sizeY() * sizeZ();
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

    /** Positive-volume overlap; boxes merely touching at a face do not intersect. */
    public boolean intersects(Box3 other) {
        return !isEmpty() && !other.isEmpty()
                && minX < other.maxX && maxX > other.minX
                && minY < other.maxY && maxY > other.minY
                && minZ < other.maxZ && maxZ > other.minZ;
    }

    /** Overlap or shared face/edge/corner (inclusive, for spatial queries). */
    public boolean touchesOrIntersects(Box3 other) {
        return !isEmpty() && !other.isEmpty()
                && minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /** Inclusive of faces: a point exactly on the surface is contained. */
    public boolean containsPoint(double x, double y, double z) {
        return !isEmpty()
                && x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    public boolean contains(Box3 other) {
        return !other.isEmpty() && !isEmpty()
                && other.minX >= minX && other.maxX <= maxX
                && other.minY >= minY && other.maxY <= maxY
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    public Box3 expand(double dx, double dy, double dz) {
        if (isEmpty()) {
            return this;
        }
        return new Box3(minX - dx, minY - dy, minZ - dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    public Box3 expand(double amount) {
        return expand(amount, amount, amount);
    }

    public Box3 move(double dx, double dy, double dz) {
        if (isEmpty()) {
            return this;
        }
        return new Box3(minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    /** Smallest box containing both; union with {@link #EMPTY} is the other box. */
    public Box3 union(Box3 other) {
        if (isEmpty()) {
            return other;
        }
        if (other.isEmpty()) {
            return this;
        }
        return new Box3(Math.min(minX, other.minX), Math.min(minY, other.minY),
                Math.min(minZ, other.minZ), Math.max(maxX, other.maxX),
                Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
    }

    /** Overlap region, or {@link #EMPTY} when there is no positive-volume overlap. */
    public Box3 intersection(Box3 other) {
        if (!intersects(other)) {
            return EMPTY;
        }
        return new Box3(Math.max(minX, other.minX), Math.max(minY, other.minY),
                Math.max(minZ, other.minZ), Math.min(maxX, other.maxX),
                Math.min(maxY, other.maxY), Math.min(maxZ, other.maxZ));
    }

    /** Squared distance from a point to this box; 0 when the point is inside. */
    public double distanceSquaredToPoint(double x, double y, double z) {
        if (isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = x < minX ? minX - x : (x > maxX ? x - maxX : 0.0);
        double dy = y < minY ? minY - y : (y > maxY ? y - maxY : 0.0);
        double dz = z < minZ ? minZ - z : (z > maxZ ? z - maxZ : 0.0);
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Slab-method ray test. Returns the entry parameter {@code t >= 0}
     * (distance along the direction vector, which need not be normalised),
     * 0 when the origin is inside, or empty when the ray misses.
     */
    public OptionalDouble rayEntry(double ox, double oy, double oz,
                                   double dx, double dy, double dz) {
        if (isEmpty()) {
            return OptionalDouble.empty();
        }
        double tMin = 0.0;
        double tMax = Double.POSITIVE_INFINITY;

        double[] origin = {ox, oy, oz};
        double[] dir = {dx, dy, dz};
        double[] lo = {minX, minY, minZ};
        double[] hi = {maxX, maxY, maxZ};
        for (int axis = 0; axis < 3; axis++) {
            if (dir[axis] == 0.0) {
                if (origin[axis] < lo[axis] || origin[axis] > hi[axis]) {
                    return OptionalDouble.empty();
                }
            } else {
                double inv = 1.0 / dir[axis];
                double t1 = (lo[axis] - origin[axis]) * inv;
                double t2 = (hi[axis] - origin[axis]) * inv;
                if (t1 > t2) {
                    double swap = t1;
                    t1 = t2;
                    t2 = swap;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) {
                    return OptionalDouble.empty();
                }
            }
        }
        return OptionalDouble.of(tMin);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Box3 box)) {
            return false;
        }
        if (isEmpty() && box.isEmpty()) {
            return true;
        }
        return Double.compare(minX, box.minX) == 0 && Double.compare(minY, box.minY) == 0
                && Double.compare(minZ, box.minZ) == 0 && Double.compare(maxX, box.maxX) == 0
                && Double.compare(maxY, box.maxY) == 0 && Double.compare(maxZ, box.maxZ) == 0;
    }

    @Override
    public int hashCode() {
        if (isEmpty()) {
            return 0;
        }
        int result = Double.hashCode(minX);
        result = 31 * result + Double.hashCode(minY);
        result = 31 * result + Double.hashCode(minZ);
        result = 31 * result + Double.hashCode(maxX);
        result = 31 * result + Double.hashCode(maxY);
        result = 31 * result + Double.hashCode(maxZ);
        return result;
    }

    @Override
    public String toString() {
        return isEmpty() ? "Box3[empty]"
                : "Box3[(" + minX + "," + minY + "," + minZ + ")-("
                + maxX + "," + maxY + "," + maxZ + ")]";
    }
}
