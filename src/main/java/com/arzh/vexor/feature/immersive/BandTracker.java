/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Per-subject band memory with hysteresis, so a subject hovering on a band
 * edge does not flicker between tick rates / render tiers every tick.
 *
 * <p>A tracked subject only moves to a farther band after crossing the edge
 * by {@code hysteresisMargin} (fraction of the radius), and only moves back
 * nearer after coming inside the edge by the same margin. Large jumps
 * (teleport, chunk reload) cross several bands in one call.
 *
 * <p>Memory is bounded by {@code maxTracked}: once full, new subjects get
 * their raw band untracked (scaling still applies, just without hysteresis)
 * rather than growing without limit. Callers should {@link #remove(long)}
 * on subject removal and {@link #clear()} on level unload / config change.
 *
 * <p>Not thread-safe. One tracker per thread/level.
 */
public final class BandTracker {

    private final ImmersiveConfig config;
    private final int maxTracked;
    private final Map<Long, DistanceBand> bands;

    public BandTracker(ImmersiveConfig config, int maxTracked) {
        this.config = Objects.requireNonNull(config, "config");
        if (maxTracked < 1) {
            throw new IllegalArgumentException("maxTracked must be >= 1: " + maxTracked);
        }
        this.maxTracked = maxTracked;
        this.bands = new HashMap<>();
    }

    public BandTracker(ImmersiveConfig config) {
        this(config, 8192);
    }

    /** Band for this subject now, applying hysteresis against its previous band. */
    public DistanceBand nextBand(long id, double distanceSquared) {
        DistanceBand raw = DistanceBand.fromDistanceSquared(distanceSquared, config);
        if (Double.isNaN(distanceSquared)) {
            return DistanceBand.NEAR; // fail open; do not poison the tracker
        }
        DistanceBand previous = bands.get(id);
        if (previous == null) {
            if (bands.size() < maxTracked) {
                bands.put(id, raw);
            }
            return raw;
        }
        DistanceBand adjusted = applyHysteresis(previous, distanceSquared);
        bands.put(id, adjusted);
        return adjusted;
    }

    private DistanceBand applyHysteresis(DistanceBand current, double distanceSquared) {
        double margin = config.hysteresisMargin();
        DistanceBand band = current;

        // Move farther while beyond the next edge plus margin.
        while (band != DistanceBand.EXTREME) {
            double edge = outerEdgeSquared(band);
            double threshold = edge * (1.0 + margin) * (1.0 + margin);
            if (distanceSquared > threshold) {
                band = band.farther();
            } else {
                break;
            }
        }
        // Move nearer while inside this band's inner edge minus margin.
        while (band != DistanceBand.NEAR) {
            double innerEdge = outerEdgeSquared(band.nearer());
            double threshold = innerEdge * (1.0 - margin) * (1.0 - margin);
            if (distanceSquared <= threshold) {
                band = band.nearer();
            } else {
                break;
            }
        }
        return band;
    }

    private double outerEdgeSquared(DistanceBand band) {
        return switch (band) {
            case NEAR -> config.nearRadiusSquared();
            case MID -> config.midRadiusSquared();
            case FAR, EXTREME -> config.farRadiusSquared();
        };
    }

    public void remove(long id) {
        bands.remove(id);
    }

    public void clear() {
        bands.clear();
    }

    public int trackedCount() {
        return bands.size();
    }
}
