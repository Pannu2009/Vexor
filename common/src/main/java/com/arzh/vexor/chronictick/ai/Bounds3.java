package com.arzh.vexor.chronictick.ai;

/**
 * Immutable axis-aligned box with exact double coordinates. No rounding is
 * applied anywhere: sub-block precision is part of observable behaviour
 * (spec section 5.2).
 *
 * <p>Two intersection flavours are kept distinct because mixing them up is a
 * parity bug: {@link #touchesOrOverlaps(Bounds3)} counts shared faces as a
 * hit (used for spatial queries, where entities exactly on a box face must
 * be included, spec section 5.3), while {@link #overlapsVolume(Bounds3)}
 * requires a positive-volume overlap (used for collision emptiness proofs).
 */
public record Bounds3(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

    public Bounds3 {
        if (!Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)) {
            throw new IllegalArgumentException("bounds must be finite");
        }
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("bounds min must not exceed max");
        }
    }

    /** Box of an entity standing at (x, y, z) with the given width and height. */
    public static Bounds3 aroundEntity(double x, double y, double z, double width, double height) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(width) || !Double.isFinite(height) || width < 0.0 || height < 0.0) {
            throw new IllegalArgumentException("entity position/size must be finite and size non-negative");
        }
        double half = width / 2.0;
        return new Bounds3(x - half, y, z - half, x + half, y + height, z + half);
    }

    /** True when the box has no volume on at least one axis. */
    public boolean isEmptyVolume() {
        return minX >= maxX || minY >= maxY || minZ >= maxZ;
    }

    /** Inclusive intersection: sharing a face, edge, or corner counts. */
    public boolean touchesOrOverlaps(Bounds3 other) {
        return minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /** Strict intersection: the overlap must have positive volume. */
    public boolean overlapsVolume(Bounds3 other) {
        return minX < other.maxX && maxX > other.minX
                && minY < other.maxY && maxY > other.minY
                && minZ < other.maxZ && maxZ > other.minZ;
    }

    public boolean containsInclusive(double x, double y, double z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public Bounds3 expand(double dx, double dy, double dz) {
        return new Bounds3(minX - dx, minY - dy, minZ - dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    public Bounds3 translate(double dx, double dy, double dz) {
        return new Bounds3(minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    public Bounds3 union(Bounds3 other) {
        return new Bounds3(
                Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
    }

    public double widthX() {
        return maxX - minX;
    }

    public double heightY() {
        return maxY - minY;
    }

    public double widthZ() {
        return maxZ - minZ;
    }
}
