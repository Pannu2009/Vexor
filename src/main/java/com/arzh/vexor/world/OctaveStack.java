package com.arzh.vexor.world;

/**
 * Fractal sum of gradient-noise octaves: each successive octave samples at
 * frequency multiplied by lacunarity and contributes amplitude multiplied
 * by persistence. The sum is divided by the total amplitude, so the output
 * range does not grow with octave count.
 *
 * <p>Each octave gets its own decorrelated seed (golden-ratio stride
 * through the integer finaliser), so octaves do not visibly correlate.
 */
public final class OctaveStack implements SampleSource {

    /**
     * Octave cap. At 16 octaves with the default lacunarity 2, the finest
     * octave runs at 2^15 = 32768x base frequency; beyond that, double
     * precision at world-border coordinates and vanishing amplitude make
     * extra octaves cost without changing results meaningfully.
     */
    public static final int MAX_OCTAVES = 16;

    /** 2^64 / golden ratio, odd — standard seed-stride constant. */
    private static final long SEED_STRIDE = 0x9E3779B97F4A7C15L;

    private final GradientField[] octaves;
    private final double lacunarity;
    private final double persistence;
    private final double amplitudeSum;

    public OctaveStack(long seed, int octaveCount, double lacunarity, double persistence) {
        if (octaveCount < 1 || octaveCount > MAX_OCTAVES) {
            throw new IllegalArgumentException(
                    "octaveCount must be 1.." + MAX_OCTAVES + ", got " + octaveCount);
        }
        if (!(lacunarity > 0.0) || !Double.isFinite(lacunarity)) {
            throw new IllegalArgumentException("lacunarity must be positive finite");
        }
        if (!(persistence > 0.0) || !Double.isFinite(persistence)) {
            throw new IllegalArgumentException("persistence must be positive finite");
        }
        this.lacunarity = lacunarity;
        this.persistence = persistence;
        this.octaves = new GradientField[octaveCount];
        double amp = 1.0;
        double sum = 0.0;
        for (int i = 0; i < octaveCount; i++) {
            octaves[i] = new GradientField(GradientField.mix64(seed + SEED_STRIDE * i));
            sum += amp;
            amp *= persistence;
        }
        this.amplitudeSum = sum;
    }

    /** Convenience: lacunarity 2 (frequency doubling), persistence 0.5. */
    public OctaveStack(long seed, int octaveCount) {
        this(seed, octaveCount, 2.0, 0.5);
    }

    public int octaveCount() {
        return octaves.length;
    }

    @Override
    public double sample(double x, double y, double z) {
        double total = 0.0;
        double amplitude = 1.0;
        double frequency = 1.0;
        for (GradientField octave : octaves) {
            total += amplitude * octave.sample(
                    x * frequency, y * frequency, z * frequency);
            amplitude *= persistence;
            frequency *= lacunarity;
        }
        return total / amplitudeSum;
    }
}
