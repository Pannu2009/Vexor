package com.arzh.vexor.mindtrim;

/**
 * Fast two-argument arctangent from a precomputed one-dimensional table.
 *
 * The table stores atan(r) for r in [0, 1] at evenly spaced steps. Any
 * atan2(y, x) call folds into the first octant by taking the ratio of the
 * smaller absolute component to the larger one, interpolating in the table,
 * then unfolding with the appropriate quadrant offset. Error against
 * Math.atan2 stays well under a thousandth of a radian.
 */
public final class AngleTable {

    private static final int STEPS = 1024;
    private static final float[] ATAN_RATIO = new float[STEPS + 1];
    private static final double HALF_PI = Math.PI / 2.0;

    static {
        build();
    }

    private AngleTable() {
    }

    /** (Re)builds the table. Safe to call repeatedly; result is identical. */
    public static void build() {
        for (int i = 0; i <= STEPS; i++) {
            ATAN_RATIO[i] = (float) Math.atan(i / (double) STEPS);
        }
    }

    /** Approximation of Math.atan2(y, x), returned as a float. */
    public static float atan2(double y, double x) {
        if (x == 0.0 && y == 0.0) {
            return 0.0f;
        }
        double ax = Math.abs(x);
        double ay = Math.abs(y);
        double octant = ay <= ax
                ? interpolate(ay / ax)
                : HALF_PI - interpolate(ax / ay);
        double angle;
        if (x >= 0.0) {
            angle = y >= 0.0 ? octant : -octant;
        } else {
            angle = y >= 0.0 ? Math.PI - octant : octant - Math.PI;
        }
        return (float) angle;
    }

    private static double interpolate(double ratio) {
        double scaled = ratio * STEPS;
        int index = (int) scaled;
        if (index >= STEPS) {
            return ATAN_RATIO[STEPS];
        }
        double fraction = scaled - index;
        float low = ATAN_RATIO[index];
        return low + (ATAN_RATIO[index + 1] - low) * fraction;
    }
}
