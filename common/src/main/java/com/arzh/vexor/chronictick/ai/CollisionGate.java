package com.arzh.vexor.chronictick.ai;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * Short-circuits collision queries that provably return empty
 * (spec section 5.2): the query box has no volume, or every section it
 * overlaps is known to contain nothing collidable.
 *
 * <p>Anything else — unknown occupancy, an occupied section, or a box so
 * large that enumerating its sections costs more than the query — resolves
 * to {@link Decision#MUST_QUERY}, i.e. the caller runs the real query.
 * This gate can only ever skip work, never change a result.
 */
public final class CollisionGate {

    public enum Decision {
        MUST_QUERY,
        PROVEN_EMPTY
    }

    static final int MAX_SECTIONS_PER_PROOF = 8192;

    private CollisionGate() {
    }

    /**
     * @param occupancyKnown   false if section occupancy is not tracked for
     *                         this world/phase; forces a real query
     * @param sectionOccupied  true if the section holds anything collidable
     *                         that a query could return
     */
    public static Decision decide(
            AiConfig config, Bounds3 queryBox, boolean occupancyKnown, Predicate<SectionKey> sectionOccupied) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(queryBox, "queryBox");
        Objects.requireNonNull(sectionOccupied, "sectionOccupied");

        if (!config.canSkipMovementChecks()) {
            return Decision.MUST_QUERY;
        }
        if (queryBox.isEmptyVolume()) {
            return Decision.PROVEN_EMPTY;
        }
        if (!occupancyKnown) {
            return Decision.MUST_QUERY;
        }

        int minSx = sectionOf(queryBox.minX());
        int maxSx = sectionOf(queryBox.maxX());
        int minSy = sectionOf(queryBox.minY());
        int maxSy = sectionOf(queryBox.maxY());
        int minSz = sectionOf(queryBox.minZ());
        int maxSz = sectionOf(queryBox.maxZ());
        long sectionCount = (long) (maxSx - minSx + 1) * (maxSy - minSy + 1) * (maxSz - minSz + 1);
        if (sectionCount <= 0 || sectionCount > MAX_SECTIONS_PER_PROOF) {
            return Decision.MUST_QUERY;
        }

        for (int sx = minSx; sx <= maxSx; sx++) {
            for (int sy = minSy; sy <= maxSy; sy++) {
                for (int sz = minSz; sz <= maxSz; sz++) {
                    if (sectionOccupied.test(new SectionKey(sx, sy, sz))) {
                        return Decision.MUST_QUERY;
                    }
                }
            }
        }
        return Decision.PROVEN_EMPTY;
    }

    private static int sectionOf(double coordinate) {
        return Math.floorDiv(SectionKey.floorToInt(coordinate), SectionKey.SECTION_SIZE);
    }
}
