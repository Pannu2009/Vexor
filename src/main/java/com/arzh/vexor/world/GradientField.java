package com.arzh.vexor.world;

/**
 * One octave of 3D gradient (Perlin-style) noise, implemented from the
 * textbook description: a seeded permutation of 0..255 selects one of the
 * 12 cube-edge gradients at each lattice corner, corner contributions are
 * blended with the quintic fade curve 6t^5 - 15t^4 + 10t^3.
 *
 * <p>Setup (permutation shuffle) is paid once at construction; sampling is
 * allocation-free primitive math. Deterministic: seed fully determines the
 * field, on any JVM, because only integer arithmetic and IEEE double
 * operations in a fixed order are used.
 */
public final class GradientField implements SampleSource {

    /** Permutation size: 2^8, so lattice hashing is a mask, not a modulo. */
    private static final int TABLE = 256;
    private static final int MASK = TABLE - 1;

    /**
     * The 12 edge-midpoint gradient directions of a cube (textbook set for
     * 3D gradient noise). Components are -1/0/1; not normalised, the output
     * scale below accounts for their length.
     */
    private static final int[][] GRADIENTS = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0},
            {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
            {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1},
    };

    /**
     * Output scale. A corner contribution is a gradient (length sqrt(2))
     * dotted with an offset whose components lie in [-1, 1]; the blended
     * result for this gradient set is bounded by about 0.71 in magnitude
     * (the known bound for unit-ish 3D gradient noise with these gradients
     * is ~1/sqrt(2)). Scaling by sqrt(2) maps that bound to ~1. Values may
     * exceed [-1, 1] by a hair at rare points; callers must not clamp
     * assumptions on exact bounds.
     */
    private static final double OUTPUT_SCALE = Math.sqrt(2.0);

    /** Doubled permutation so hash chains never need a wrap check. */
    private final int[] perm = new int[TABLE * 2];

    public GradientField(long seed) {
        int[] base = new int[TABLE];
        for (int i = 0; i < TABLE; i++) {
            base[i] = i;
        }
        // Fisher-Yates shuffle driven by xorshift64 seeded through a
        // SplitMix64-style finaliser (standard published integer mixing;
        // constants are the well-known Stafford/Vigna mix multipliers).
        long state = mix64(seed);
        if (state == 0L) {
            state = 0x9E3779B97F4A7C15L; // xorshift must not start at zero
        }
        for (int i = TABLE - 1; i > 0; i--) {
            state ^= state << 13;
            state ^= state >>> 7;
            state ^= state << 17;
            int j = (int) ((state >>> 11) % (i + 1));
            int tmp = base[i];
            base[i] = base[j];
            base[j] = tmp;
        }
        for (int i = 0; i < TABLE * 2; i++) {
            perm[i] = base[i & MASK];
        }
    }

    /** SplitMix64 finaliser: decorrelates nearby seeds. */
    static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    @Override
    public double sample(double x, double y, double z) {
        // Lattice cell containing the point; fractional offsets in [0, 1).
        int cellX = (int) Math.floor(x);
        int cellY = (int) Math.floor(y);
        int cellZ = (int) Math.floor(z);
        double fx = x - cellX;
        double fy = y - cellY;
        double fz = z - cellZ;

        int ix = cellX & MASK;
        int iy = cellY & MASK;
        int iz = cellZ & MASK;

        double u = fade(fx);
        double v = fade(fy);
        double w = fade(fz);

        // Hash each of the 8 corners through the permutation chain.
        int a = perm[ix] + iy;
        int aa = perm[a] + iz;
        int ab = perm[a + 1] + iz;
        int b = perm[ix + 1] + iy;
        int ba = perm[b] + iz;
        int bb = perm[b + 1] + iz;

        double x1 = lerp(u,
                corner(perm[aa], fx, fy, fz),
                corner(perm[ba], fx - 1, fy, fz));
        double x2 = lerp(u,
                corner(perm[ab], fx, fy - 1, fz),
                corner(perm[bb], fx - 1, fy - 1, fz));
        double y1 = lerp(v, x1, x2);

        double x3 = lerp(u,
                corner(perm[aa + 1], fx, fy, fz - 1),
                corner(perm[ba + 1], fx - 1, fy, fz - 1));
        double x4 = lerp(u,
                corner(perm[ab + 1], fx, fy - 1, fz - 1),
                corner(perm[bb + 1], fx - 1, fy - 1, fz - 1));
        double y2 = lerp(v, x3, x4);

        return lerp(w, y1, y2) * OUTPUT_SCALE;
    }

    private static double corner(int hash, double dx, double dy, double dz) {
        int[] g = GRADIENTS[hash % GRADIENTS.length];
        return g[0] * dx + g[1] * dy + g[2] * dz;
    }

    /** Quintic fade: zero first and second derivatives at 0 and 1. */
    private static double fade(double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }
}
