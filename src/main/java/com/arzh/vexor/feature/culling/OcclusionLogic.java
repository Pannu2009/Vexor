package com.arzh.vexor.feature.culling;

/**
 * Pure occlusion decision logic. No Minecraft classes: the client adapter
 * supplies a {@link BlockProbe} over the live world and sample points on the
 * entity. Fail-open by construction: anything unknown, stale or degenerate
 * means "render".
 */
public final class OcclusionLogic {
    public enum BlockKind { OPEN, OPAQUE_FULL_CUBE, UNKNOWN }

    @FunctionalInterface
    public interface BlockProbe {
        BlockKind probe(int blockX, int blockY, int blockZ);
    }

    private OcclusionLogic() {}

    /**
     * True only when every sample ray is blocked by at least one opaque full
     * cube strictly between camera and sample point. The camera voxel and the
     * sample voxel themselves never count as blockers (an entity standing in
     * leaves, or a camera inside a block, must stay visible).
     */
    public static boolean allSamplesBlocked(BlockProbe probe,
                                            double camX, double camY, double camZ,
                                            double[][] samples) {
        if (probe == null || samples == null || samples.length == 0) return false;
        if (!Double.isFinite(camX) || !Double.isFinite(camY) || !Double.isFinite(camZ)) return false;
        // Camera inside an opaque block: never hide anything.
        if (probe.probe(floor(camX), floor(camY), floor(camZ)) == BlockKind.OPAQUE_FULL_CUBE) {
            return false;
        }
        for (double[] s : samples) {
            if (s == null || s.length < 3
                    || !Double.isFinite(s[0]) || !Double.isFinite(s[1]) || !Double.isFinite(s[2])) {
                return false;
            }
            if (!rayBlocked(probe, camX, camY, camZ, s[0], s[1], s[2])) return false;
        }
        return true;
    }

    /** Voxel traversal (Amanatides &amp; Woo DDA) from camera to target. */
    public static boolean rayBlocked(BlockProbe probe,
                                     double x0, double y0, double z0,
                                     double x1, double y1, double z1) {
        int bx = floor(x0), by = floor(y0), bz = floor(z0);
        int tx = floor(x1), ty = floor(y1), tz = floor(z1);
        if (bx == tx && by == ty && bz == tz) return false;

        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double tDeltaX = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double tDeltaY = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double tDeltaZ = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
        double tMaxX = dx == 0 ? Double.POSITIVE_INFINITY
                : ((dx > 0 ? bx + 1.0 - x0 : x0 - bx)) * tDeltaX;
        double tMaxY = dy == 0 ? Double.POSITIVE_INFINITY
                : ((dy > 0 ? by + 1.0 - y0 : y0 - by)) * tDeltaY;
        double tMaxZ = dz == 0 ? Double.POSITIVE_INFINITY
                : ((dz > 0 ? bz + 1.0 - z0 : z0 - bz)) * tDeltaZ;

        // Bound the walk so a pathological ray can never spin.
        int maxSteps = Math.abs(tx - bx) + Math.abs(ty - by) + Math.abs(tz - bz) + 2;
        if (maxSteps > 1024) return false;
        for (int i = 0; i < maxSteps; i++) {
            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) { bx += stepX; tMaxX += tDeltaX; }
            else if (tMaxY <= tMaxZ)              { by += stepY; tMaxY += tDeltaY; }
            else                                  { bz += stepZ; tMaxZ += tDeltaZ; }
            if (bx == tx && by == ty && bz == tz) return false; // reached target voxel
            BlockKind kind = probe.probe(bx, by, bz);
            if (kind == BlockKind.OPAQUE_FULL_CUBE) return true;
            if (kind == BlockKind.UNKNOWN) return false; // unknown = render
        }
        return false;
    }

    /** Sample points per entity in the flat buffer form. */
    public static final int SAMPLE_COUNT = 7;

    /**
     * Allocation-free form of {@link #samplesFor}: fills a caller-owned
     * buffer of at least {@code SAMPLE_COUNT * 3} doubles (x,y,z triples)
     * and returns the sample count. The render hot path reuses one buffer
     * instead of allocating a double[7][3] per check.
     */
    public static int fillSamples(double[] out, double minX, double minY, double minZ,
                                  double maxX, double maxY, double maxZ) {
        double insetX = (maxX - minX) * 0.15, insetZ = (maxZ - minZ) * 0.15;
        double midY = (minY + maxY) / 2.0;
        double lowY = minY + (maxY - minY) * 0.1, highY = minY + (maxY - minY) * 0.9;
        double cx = (minX + maxX) / 2.0, cz = (minZ + maxZ) / 2.0;
        out[0] = cx; out[1] = midY; out[2] = cz;
        out[3] = minX + insetX; out[4] = midY; out[5] = minZ + insetZ;
        out[6] = maxX - insetX; out[7] = midY; out[8] = minZ + insetZ;
        out[9] = minX + insetX; out[10] = midY; out[11] = maxZ - insetZ;
        out[12] = maxX - insetX; out[13] = midY; out[14] = maxZ - insetZ;
        out[15] = cx; out[16] = lowY; out[17] = cz;
        out[18] = cx; out[19] = highY; out[20] = cz;
        return SAMPLE_COUNT;
    }

    /** Flat-buffer form of {@link #allSamplesBlocked}; same fail-open rules. */
    public static boolean allSamplesBlockedFlat(BlockProbe probe,
                                                double camX, double camY, double camZ,
                                                double[] flatSamples, int sampleCount) {
        if (probe == null || flatSamples == null || sampleCount <= 0
                || flatSamples.length < sampleCount * 3) return false;
        if (!Double.isFinite(camX) || !Double.isFinite(camY) || !Double.isFinite(camZ)) return false;
        if (probe.probe(floor(camX), floor(camY), floor(camZ)) == BlockKind.OPAQUE_FULL_CUBE) {
            return false;
        }
        for (int i = 0; i < sampleCount; i++) {
            double sx = flatSamples[i * 3], sy = flatSamples[i * 3 + 1], sz = flatSamples[i * 3 + 2];
            if (!Double.isFinite(sx) || !Double.isFinite(sy) || !Double.isFinite(sz)) return false;
            if (!rayBlocked(probe, camX, camY, camZ, sx, sy, sz)) return false;
        }
        return true;
    }

    /**
     * Flat-buffer form with a hard voxel-probe budget: every
     * {@code probe} call (camera voxel included) spends one unit of
     * {@code voxelBudget[0]}; when it runs out the check fails open
     * (render) instead of probing further. This bounds total block
     * probes per window, not just the number of checks admitted.
     */
    public static boolean allSamplesBlockedFlatBudgeted(
            BlockProbe probe, double camX, double camY, double camZ,
            double[] flatSamples, int sampleCount, int[] voxelBudget) {
        if (voxelBudget == null || voxelBudget.length == 0) return false;
        BlockProbe budgeted = (x, y, z) -> {
            if (voxelBudget[0] <= 0) return BlockKind.UNKNOWN; // fail open
            voxelBudget[0]--;
            return probe == null ? BlockKind.UNKNOWN : probe.probe(x, y, z);
        };
        return allSamplesBlockedFlat(budgeted, camX, camY, camZ, flatSamples, sampleCount);
    }

    /** Seven sample points: centre, four inset mid-height corners, low/high centre. */
    public static double[][] samplesFor(double minX, double minY, double minZ,
                                        double maxX, double maxY, double maxZ) {
        double insetX = (maxX - minX) * 0.15, insetZ = (maxZ - minZ) * 0.15;
        double midY = (minY + maxY) / 2.0;
        double lowY = minY + (maxY - minY) * 0.1, highY = minY + (maxY - minY) * 0.9;
        double cx = (minX + maxX) / 2.0, cz = (minZ + maxZ) / 2.0;
        return new double[][] {
            {cx, midY, cz},
            {minX + insetX, midY, minZ + insetZ},
            {maxX - insetX, midY, minZ + insetZ},
            {minX + insetX, midY, maxZ - insetZ},
            {maxX - insetX, midY, maxZ - insetZ},
            {cx, lowY, cz},
            {cx, highY, cz},
        };
    }

    static int floor(double v) { return (int) Math.floor(v); }
}
