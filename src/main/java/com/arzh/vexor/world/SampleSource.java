package com.arzh.vexor.world;

/**
 * A deterministic scalar field over 3D space: the same coordinates always
 * yield the bit-identical value from the same source instance, and from any
 * other instance built with the same seed and parameters.
 */
@FunctionalInterface
public interface SampleSource {

    /** Noise value at (x, y, z), roughly in [-1, 1] for VEXOR fields. */
    double sample(double x, double y, double z);
}
