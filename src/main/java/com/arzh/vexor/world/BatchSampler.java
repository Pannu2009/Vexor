package com.arzh.vexor.world;

import java.util.Objects;

/**
 * Batch sampling into caller-owned arrays: no per-sample allocation, and
 * repeated points in a batch hit the memo when the source is memoised.
 * Results are bit-identical to calling {@link SampleSource#sample}
 * point by point.
 */
public final class BatchSampler {

    private final SampleSource source;
    private final FieldCounters counters;

    public BatchSampler(SampleSource source, FieldCounters counters) {
        this.source = Objects.requireNonNull(source, "source");
        this.counters = Objects.requireNonNull(counters, "counters");
    }

    /**
     * Samples a regular grid: origin (ox, oy, oz), step (dx, dy, dz),
     * counts (nx, ny, nz). Writes nx*ny*nz values into {@code out} in
     * x-fastest order: index = x + nx * (y + ny * z).
     *
     * @return number of samples written
     */
    public int sampleGrid(double ox, double oy, double oz,
                          double dx, double dy, double dz,
                          int nx, int ny, int nz,
                          double[] out) {
        Objects.requireNonNull(out, "out");
        if (nx < 0 || ny < 0 || nz < 0) {
            throw new IllegalArgumentException("grid counts must be >= 0");
        }
        long total = (long) nx * ny * nz;
        if (total > out.length) {
            throw new IllegalArgumentException(
                    "grid needs " + total + " slots, out has " + out.length);
        }
        int i = 0;
        for (int z = 0; z < nz; z++) {
            double pz = oz + z * dz;
            for (int y = 0; y < ny; y++) {
                double py = oy + y * dy;
                for (int x = 0; x < nx; x++) {
                    out[i++] = source.sample(ox + x * dx, py, pz);
                }
            }
        }
        counters.countBatch(i);
        return i;
    }

    /**
     * Samples interleaved points: {@code xyz} holds (x, y, z) triples,
     * {@code out} receives one value per triple.
     *
     * @return number of samples written
     */
    public int samplePoints(double[] xyz, double[] out) {
        Objects.requireNonNull(xyz, "xyz");
        Objects.requireNonNull(out, "out");
        if (xyz.length % 3 != 0) {
            throw new IllegalArgumentException("xyz length must be a multiple of 3");
        }
        int points = xyz.length / 3;
        if (points > out.length) {
            throw new IllegalArgumentException(
                    "need " + points + " slots, out has " + out.length);
        }
        for (int p = 0; p < points; p++) {
            out[p] = source.sample(xyz[p * 3], xyz[p * 3 + 1], xyz[p * 3 + 2]);
        }
        counters.countBatch(points);
        return points;
    }
}
