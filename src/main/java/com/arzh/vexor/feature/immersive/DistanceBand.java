/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

/** Distance band of a subject relative to the reference point (player/camera). */
public enum DistanceBand {
    NEAR,
    MID,
    FAR,
    EXTREME;

    /** Band for a squared distance. NaN is treated as NEAR (fail open: full rate). */
    public static DistanceBand fromDistanceSquared(double distanceSquared, ImmersiveConfig config) {
        if (Double.isNaN(distanceSquared) || distanceSquared <= config.nearRadiusSquared()) {
            return NEAR;
        }
        if (distanceSquared <= config.midRadiusSquared()) {
            return MID;
        }
        if (distanceSquared <= config.farRadiusSquared()) {
            return FAR;
        }
        return EXTREME;
    }

    public DistanceBand farther() {
        return switch (this) {
            case NEAR -> MID;
            case MID -> FAR;
            case FAR, EXTREME -> EXTREME;
        };
    }

    public DistanceBand nearer() {
        return switch (this) {
            case EXTREME -> FAR;
            case FAR -> MID;
            case MID, NEAR -> NEAR;
        };
    }
}
