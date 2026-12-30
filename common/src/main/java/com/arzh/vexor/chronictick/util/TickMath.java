package com.arzh.vexor.chronictick.util;

/**
 * Hot-path math helpers (spec section 7.3).
 *
 * <p>Every helper here is either bit-identical to the obvious
 * {@link Math} formulation or exact integer arithmetic. Nothing in this
 * class approximates a value that could feed gameplay; squared distances
 * are provided so callers can compare against a squared radius instead
 * of paying for a square root.
 */
public final class TickMath {

    private TickMath() {
    }

    public static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }

    public static long clamp(long value, long min, long max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    /** Linear interpolation; {@code t} is not clamped. */
    public static double lerp(double t, double start, double end) {
        return start + t * (end - start);
    }

    public static float lerp(float t, float start, float end) {
        return start + t * (end - start);
    }

    /** Inverse of {@link #lerp(double, double, double)}; range must be non-empty. */
    public static double inverseLerp(double value, double start, double end) {
        return (value - start) / (end - start);
    }

    /** Floor to int, correct for negative values (unlike a plain cast). */
    public static int floorToInt(double value) {
        int truncated = (int) value;
        return value < truncated ? truncated - 1 : truncated;
    }

    public static int ceilToInt(double value) {
        int truncated = (int) value;
        return value > truncated ? truncated + 1 : truncated;
    }

    /** Squared 3D distance. Compare against a squared radius; no root taken. */
    public static double distanceSquared(double x1, double y1, double z1,
                                         double x2, double y2, double z2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Squared horizontal (XZ) distance, ignoring height. */
    public static double horizontalDistanceSquared(double x1, double z1, double x2, double z2) {
        double dx = x2 - x1;
        double dz = z2 - z1;
        return dx * dx + dz * dz;
    }

    /** True when the point is within {@code radius} (inclusive) of the centre. */
    public static boolean withinRadius(double x, double y, double z,
                                       double cx, double cy, double cz, double radius) {
        return distanceSquared(x, y, z, cx, cy, cz) <= radius * radius;
    }

    public static boolean isPowerOfTwo(int value) {
        return value > 0 && (value & (value - 1)) == 0;
    }

    /** Smallest power of two greater than or equal to {@code value} (minimum 1). */
    public static int nextPowerOfTwo(int value) {
        if (value <= 1) {
            return 1;
        }
        int highest = Integer.highestOneBit(value - 1);
        return highest << 1;
    }

    /**
     * 64-bit avalanche mixer for hash tables keyed by packed positions.
     * Deterministic and allocation-free; not a cryptographic hash.
     */
    public static long mix64(long value) {
        value ^= value >>> 33;
        value *= 0xff51afd7ed558ccdL;
        value ^= value >>> 33;
        value *= 0xc4ceb9fe1a85ec53L;
        value ^= value >>> 33;
        return value;
    }

    /** Bucket index in {@code [0, capacity)}; capacity must be a power of two. */
    public static int bucketFor(long key, int capacity) {
        return (int) (mix64(key) & (capacity - 1));
    }

    /** Wrap an angle in degrees into {@code [-180, 180)}. */
    public static double wrapDegrees(double degrees) {
        double wrapped = degrees % 360.0;
        if (wrapped >= 180.0) {
            wrapped -= 360.0;
        } else if (wrapped < -180.0) {
            wrapped += 360.0;
        }
        return wrapped;
    }

    /** Smallest absolute angular difference in degrees, in {@code [0, 180]}. */
    public static double angleDifference(double a, double b) {
        return Math.abs(wrapDegrees(a - b));
    }
}
