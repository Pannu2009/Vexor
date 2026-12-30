package com.arzh.vexor.chronictick.ai;

/**
 * Reuses an entity's bounding box while its exact position and size are
 * unchanged (spec section 5.2), instead of recomputing it every query.
 *
 * <p>Comparison is on the exact double bits: any movement at all, however
 * small, recomputes. There is no epsilon and no rounding, so the returned
 * box is always the box a fresh computation would produce. One instance per
 * entity; not thread-safe, like the entity it mirrors.
 */
public final class EntityBoundsCache {

    private boolean valid;
    private long xBits;
    private long yBits;
    private long zBits;
    private long widthBits;
    private long heightBits;
    private Bounds3 bounds;
    private long recomputations;

    public Bounds3 boundsFor(double x, double y, double z, double width, double height) {
        long newXBits = Double.doubleToLongBits(x);
        long newYBits = Double.doubleToLongBits(y);
        long newZBits = Double.doubleToLongBits(z);
        long newWidthBits = Double.doubleToLongBits(width);
        long newHeightBits = Double.doubleToLongBits(height);

        if (valid
                && newXBits == xBits && newYBits == yBits && newZBits == zBits
                && newWidthBits == widthBits && newHeightBits == heightBits) {
            return bounds;
        }

        // Compute first: if the inputs are invalid this throws and the old
        // cached state stays untouched.
        Bounds3 fresh = Bounds3.aroundEntity(x, y, z, width, height);
        xBits = newXBits;
        yBits = newYBits;
        zBits = newZBits;
        widthBits = newWidthBits;
        heightBits = newHeightBits;
        bounds = fresh;
        valid = true;
        recomputations++;
        return bounds;
    }

    public void invalidate() {
        valid = false;
        bounds = null;
    }

    public boolean isValid() {
        return valid;
    }

    public long recomputations() {
        return recomputations;
    }
}
