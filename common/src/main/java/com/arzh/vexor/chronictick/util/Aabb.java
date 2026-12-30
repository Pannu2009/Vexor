package com.arzh.vexor.chronictick.util;

import java.util.Optional;

/**
 * An immutable axis-aligned bounding box with {@code double} coordinates.
 *
 * <p>Semantics chosen for voxel collision/shape work:
 * <ul>
 *   <li>{@link #overlaps(Aabb)} is strict: boxes that only share a face,
 *       edge or corner do <em>not</em> overlap (their intersection volume
 *       is zero). Use {@link #touchesOrOverlaps(Aabb)} when contact counts.</li>
 *   <li>Degenerate boxes (zero size on an axis) are allowed; inverted
 *       boxes (min &gt; max) are rejected. {@link #normalized} swaps
 *       inverted corners instead of throwing.</li>
 *   <li>Every transform returns a new box; nothing mutates in place, so
 *       boxes can be shared freely between threads.</li>
 * </ul>
 */
public record Aabb(double minX, double minY, double minZ,
                   double maxX, double maxY, double maxZ) {

    public Aabb {
        if (!(minX <= maxX) || !(minY <= maxY) || !(minZ <= maxZ)) {
            throw new IllegalArgumentException(
                    "inverted or NaN box: [" + minX + ", " + minY + ", " + minZ
                            + "] -> [" + maxX + ", " + maxY + ", " + maxZ + "]");
        }
    }

    /** Box from two opposite corners in any order. */
    public static Aabb normalized(double x1, double y1, double z1,
                                  double x2, double y2, double z2) {
        return new Aabb(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    /** Unit cube occupying block cell ({@code x}, {@code y}, {@code z}). */
    public static Aabb unitCube(int x, int y, int z) {
        return new Aabb(x, y, z, x + 1.0, y + 1.0, z + 1.0);
    }

    /** Box centred at a point with the given full sizes. */
    public static Aabb centered(double cx, double cy, double cz,
                                double sizeX, double sizeY, double sizeZ) {
        double hx = sizeX * 0.5;
        double hy = sizeY * 0.5;
        double hz = sizeZ * 0.5;
        return new Aabb(cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz);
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

    public double centerX() {
        return (minX + maxX) * 0.5;
    }

    public double centerY() {
        return (minY + maxY) * 0.5;
    }

    public double centerZ() {
        return (minZ + maxZ) * 0.5;
    }

    public double volume() {
        return sizeX() * sizeY() * sizeZ();
    }

    public double surfaceArea() {
        double xy = sizeX() * sizeY();
        double yz = sizeY() * sizeZ();
        double xz = sizeX() * sizeZ();
        return 2.0 * (xy + yz + xz);
    }

    /** True when the box has zero volume (flat, line or point). */
    public boolean isDegenerate() {
        return sizeX() == 0.0 || sizeY() == 0.0 || sizeZ() == 0.0;
    }

    /** Strict overlap: shared faces/edges/corners do not count. */
    public boolean overlaps(Aabb other) {
        return minX < other.maxX && maxX > other.minX
                && minY < other.maxY && maxY > other.minY
                && minZ < other.maxZ && maxZ > other.minZ;
    }

    /** Overlap or mere contact (shared face, edge or corner). */
    public boolean touchesOrOverlaps(Aabb other) {
        return minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /** Volume of the strict intersection; 0 when boxes only touch or miss. */
    public double overlapVolume(Aabb other) {
        double ox = Math.min(maxX, other.maxX) - Math.max(minX, other.minX);
        double oy = Math.min(maxY, other.maxY) - Math.max(minY, other.minY);
        double oz = Math.min(maxZ, other.maxZ) - Math.max(minZ, other.minZ);
        if (ox <= 0.0 || oy <= 0.0 || oz <= 0.0) {
            return 0.0;
        }
        return ox * oy * oz;
    }

    public Optional<Aabb> intersection(Aabb other) {
        double loX = Math.max(minX, other.minX);
        double loY = Math.max(minY, other.minY);
        double loZ = Math.max(minZ, other.minZ);
        double hiX = Math.min(maxX, other.maxX);
        double hiY = Math.min(maxY, other.maxY);
        double hiZ = Math.min(maxZ, other.maxZ);
        if (loX > hiX || loY > hiY || loZ > hiZ) {
            return Optional.empty();
        }
        return Optional.of(new Aabb(loX, loY, loZ, hiX, hiY, hiZ));
    }

    /** Smallest box containing both boxes (bounding union / merge). */
    public Aabb union(Aabb other) {
        return new Aabb(
                Math.min(minX, other.minX),
                Math.min(minY, other.minY),
                Math.min(minZ, other.minZ),
                Math.max(maxX, other.maxX),
                Math.max(maxY, other.maxY),
                Math.max(maxZ, other.maxZ));
    }

    /**
     * True when merging with {@code other} into their bounding union adds
     * no empty space: union volume equals the two volumes minus their
     * overlap. This is the exact condition for a lossless shape merge
     * (e.g. two unit cubes sharing a full face, or one box inside another).
     */
    public boolean mergesLosslesslyWith(Aabb other) {
        if (!touchesOrOverlaps(other)) {
            return false;
        }
        double unionVolume = union(other).volume();
        double covered = volume() + other.volume() - overlapVolume(other);
        double tolerance = 1e-9 * Math.max(1.0, unionVolume);
        return Math.abs(unionVolume - covered) <= tolerance;
    }

    /** Inclusive containment: points on the boundary count as inside. */
    public boolean contains(double x, double y, double z) {
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    public boolean contains(Aabb other) {
        return other.minX >= minX && other.maxX <= maxX
                && other.minY >= minY && other.maxY <= maxY
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    /** Grows (positive) or shrinks (negative) every face by {@code amount}. */
    public Aabb inflate(double amount) {
        return inflate(amount, amount, amount);
    }

    public Aabb inflate(double dx, double dy, double dz) {
        return normalized(minX - dx, minY - dy, minZ - dz,
                maxX + dx, maxY + dy, maxZ + dz);
    }

    /**
     * Swept box: grows the box to also cover itself shifted by a movement
     * delta, as needed for broad-phase movement queries.
     */
    public Aabb expandTowards(double dx, double dy, double dz) {
        return new Aabb(
                Math.min(minX, minX + dx),
                Math.min(minY, minY + dy),
                Math.min(minZ, minZ + dz),
                Math.max(maxX, maxX + dx),
                Math.max(maxY, maxY + dy),
                Math.max(maxZ, maxZ + dz));
    }

    public Aabb translate(double dx, double dy, double dz) {
        return new Aabb(minX + dx, minY + dy, minZ + dz,
                maxX + dx, maxY + dy, maxZ + dz);
    }

    /** Squared distance from a point to the box; 0 when inside/on boundary. */
    public double distanceSquaredTo(double x, double y, double z) {
        double dx = axisGap(x, minX, maxX);
        double dy = axisGap(y, minY, maxY);
        double dz = axisGap(z, minZ, maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    public double distanceTo(double x, double y, double z) {
        return Math.sqrt(distanceSquaredTo(x, y, z));
    }

    private static double axisGap(double value, double lo, double hi) {
        if (value < lo) {
            return lo - value;
        }
        if (value > hi) {
            return value - hi;
        }
        return 0.0;
    }
}
