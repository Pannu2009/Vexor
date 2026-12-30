package com.arzh.vexor.chronictick.ai;

import java.util.Objects;

/**
 * Decides whether a mob's sense/awareness scan can be skipped because no
 * potential target can possibly be in range (spec section 5.1).
 *
 * <p>The skip is proof-based, never guessed: either the caller supplies a
 * true lower bound on the distance to the nearest possible target that is
 * strictly greater than the sense radius, or every section overlapping the
 * sense sphere is known to hold no target candidate. Anything unknown,
 * protected, disabled, or too large to check cheaply resolves to
 * {@link Decision#SCAN}.
 */
public final class SenseGate {

    public enum Decision {
        SCAN,
        SKIP_PROVEN_EMPTY
    }

    /** Answers section occupancy; {@code known() == false} forces a scan. */
    public interface Occupancy {
        boolean known();

        boolean hasTargetCandidate(SectionKey section);
    }

    /**
     * Upper bound on sections inspected for one proof. Beyond this the proof
     * would cost more than it saves, so the gate scans instead.
     */
    static final int MAX_SECTIONS_PER_PROOF = 4096;

    private SenseGate() {
    }

    /**
     * Distance proof. {@code nearestPossibleDistanceSquared} must be a lower
     * bound over every potential target, not a sample. Equality with the
     * radius still scans: a target exactly at the radius is in range.
     */
    public static Decision byDistanceProof(
            AiConfig config, MobContext mob, double senseRadius, double nearestPossibleDistanceSquared) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(mob, "mob");
        if (!config.canGateSenses() || mob.protectedFromAiSkip()) {
            return Decision.SCAN;
        }
        if (!Double.isFinite(senseRadius) || senseRadius < 0.0
                || Double.isNaN(nearestPossibleDistanceSquared)
                || nearestPossibleDistanceSquared < 0.0) {
            return Decision.SCAN;
        }
        return nearestPossibleDistanceSquared > senseRadius * senseRadius
                ? Decision.SKIP_PROVEN_EMPTY
                : Decision.SCAN;
    }

    /**
     * Occupancy proof: skip only if every section the sense sphere can reach
     * is known and holds no target candidate. The sphere is covered by its
     * bounding box of sections, which is a conservative superset.
     */
    public static Decision bySectionOccupancy(
            AiConfig config,
            MobContext mob,
            double x,
            double y,
            double z,
            double senseRadius,
            Occupancy occupancy) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(mob, "mob");
        Objects.requireNonNull(occupancy, "occupancy");
        if (!config.canGateSenses() || mob.protectedFromAiSkip() || !occupancy.known()) {
            return Decision.SCAN;
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(senseRadius) || senseRadius < 0.0) {
            return Decision.SCAN;
        }

        int minSectionX = sectionOf(x - senseRadius);
        int maxSectionX = sectionOf(x + senseRadius);
        int minSectionY = sectionOf(y - senseRadius);
        int maxSectionY = sectionOf(y + senseRadius);
        int minSectionZ = sectionOf(z - senseRadius);
        int maxSectionZ = sectionOf(z + senseRadius);

        long sectionCount = (long) (maxSectionX - minSectionX + 1)
                * (maxSectionY - minSectionY + 1)
                * (maxSectionZ - minSectionZ + 1);
        if (sectionCount <= 0 || sectionCount > MAX_SECTIONS_PER_PROOF) {
            return Decision.SCAN;
        }

        for (int sx = minSectionX; sx <= maxSectionX; sx++) {
            for (int sy = minSectionY; sy <= maxSectionY; sy++) {
                for (int sz = minSectionZ; sz <= maxSectionZ; sz++) {
                    if (occupancy.hasTargetCandidate(new SectionKey(sx, sy, sz))) {
                        return Decision.SCAN;
                    }
                }
            }
        }
        return Decision.SKIP_PROVEN_EMPTY;
    }

    private static int sectionOf(double coordinate) {
        return Math.floorDiv(SectionKey.floorToInt(coordinate), SectionKey.SECTION_SIZE);
    }
}
