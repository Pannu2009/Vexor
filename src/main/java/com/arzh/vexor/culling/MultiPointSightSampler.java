package com.arzh.vexor.culling;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Occlusion sampler that only reports "blocked" when every sampled point
 * of the target box is blocked. A single centre ray would hide entities
 * that are partly visible around a corner; sampling the eight inset
 * corners plus the centre makes a false hide require the whole box to be
 * covered. Corners are tested first because they are the points most
 * likely to be clear, so visible entities usually cost one ray.
 *
 * <p>Cost is bounded: at most 9 point rays per probe, and the arbiter
 * already budgets probes per frame and caches verdicts for a few frames.
 * Any ray failure propagates to the arbiter, which fails open (draws).
 */
public final class MultiPointSightSampler implements SightLineSampler {

    /** One camera-to-point ray. True = opaque geometry blocks the segment. */
    @FunctionalInterface
    public interface PointRay {
        boolean blocked(double camX, double camY, double camZ,
                        double x, double y, double z);
    }

    /** Corner inset as a fraction of box size, keeps rays off the skin. */
    static final double INSET = 0.08;

    private final PointRay ray;
    private final AtomicLong totalRays = new AtomicLong();

    public MultiPointSightSampler(PointRay ray) {
        this.ray = Objects.requireNonNull(ray, "ray");
    }

    public long totalRays() {
        return totalRays.get();
    }

    @Override
    public boolean blocked(double camX, double camY, double camZ, BoundsBox target) {
        Objects.requireNonNull(target, "target");
        double loX = lerp(target.minX(), target.maxX(), INSET);
        double hiX = lerp(target.minX(), target.maxX(), 1.0 - INSET);
        double loY = lerp(target.minY(), target.maxY(), INSET);
        double hiY = lerp(target.minY(), target.maxY(), 1.0 - INSET);
        double loZ = lerp(target.minZ(), target.maxZ(), INSET);
        double hiZ = lerp(target.minZ(), target.maxZ(), 1.0 - INSET);
        // Corners first (short-circuit on first clear point), centre last.
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? loX : hiX;
            double y = (i & 2) == 0 ? loY : hiY;
            double z = (i & 4) == 0 ? loZ : hiZ;
            totalRays.incrementAndGet();
            if (!ray.blocked(camX, camY, camZ, x, y, z)) {
                return false;
            }
        }
        totalRays.incrementAndGet();
        return ray.blocked(camX, camY, camZ,
                target.centreX(), target.centreY(), target.centreZ());
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
