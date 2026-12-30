package com.arzh.chronicx.lanec.visible;

import java.util.*;

/**
 * Classifies every loaded candidate section exactly once and builds the
 * VisibleSet, so coverage claims are auditable: visible + each cull reason
 * always sums to the candidate count. Classification priority (first match):
 * EMPTY (no geometry) -> OUT_OF_RANGE -> FRUSTUM -> OCCLUDED (not reached by
 * the caller's occlusion walk) -> VISIBLE. Frustum test is conservative
 * (p-vertex): a section touching a plane counts as inside.
 */
public final class CoverageAnalyzer {
    public enum Reason { VISIBLE, EMPTY, OUT_OF_RANGE, FRUSTUM, OCCLUDED }

    /** Axis-aligned box in section units. */
    public record Box(double minX, double minY, double minZ,
                      double maxX, double maxY, double maxZ) {
        public Box {
            if (!(minX <= maxX && minY <= maxY && minZ <= maxZ))
                throw new IllegalArgumentException("inverted box");
        }
        public static Box ofSection(SectionKey k) {
            return new Box(k.x(), k.y(), k.z(), k.x() + 1.0, k.y() + 1.0, k.z() + 1.0);
        }
    }

    /** Inward plane: inside where a*x + b*y + c*z + d >= 0. */
    public record Plane(double a, double b, double c, double d) {
        boolean boxOutside(Box box) {
            double px = a >= 0 ? box.maxX() : box.minX();
            double py = b >= 0 ? box.maxY() : box.minY();
            double pz = c >= 0 ? box.maxZ() : box.minZ();
            return a * px + b * py + c * pz + d < 0;
        }
    }

    public record Candidate(SectionKey key, Box box, int layerMask, int quadCount) {
        public Candidate {
            Objects.requireNonNull(key); Objects.requireNonNull(box);
            if (quadCount < 0) throw new IllegalArgumentException("quadCount<0");
        }
        public static Candidate of(SectionKey k, int layerMask, int quads) {
            return new Candidate(k, Box.ofSection(k), layerMask, quads);
        }
    }

    public record Report(VisibleSet visible, Map<Reason, Integer> counts,
                         Map<SectionKey, Reason> byKey, int candidates) {
        public int count(Reason r) { return counts.getOrDefault(r, 0); }
        /** Visible share of candidates that had geometry and were in range. */
        public double coverageOfDrawableInRange() {
            int denom = candidates - count(Reason.EMPTY) - count(Reason.OUT_OF_RANGE);
            return denom <= 0 ? 1.0 : (double) count(Reason.VISIBLE) / denom;
        }
        public double culledShare() {
            return candidates == 0 ? 0.0
                    : (double) (count(Reason.FRUSTUM) + count(Reason.OCCLUDED)) / candidates;
        }
        public boolean accountsForAll() {
            int sum = 0; for (int v : counts.values()) sum += v;
            return sum == candidates && byKey.size() == candidates;
        }
    }

    private CoverageAnalyzer() {}

    /**
     * @param reachable keys reached by the occlusion walk; pass null to
     *                  disable occlusion culling (everything reachable)
     * @param planes    frustum planes; empty list disables frustum culling
     * @param maxDistanceSq range limit on section-centre distance; Long.MAX_VALUE disables
     */
    public static Report analyze(Collection<Candidate> candidates, Set<SectionKey> reachable,
                                 List<Plane> planes, double camX, double camY, double camZ,
                                 long maxDistanceSq) {
        Map<Reason, Integer> counts = new EnumMap<>(Reason.class);
        Map<SectionKey, Reason> byKey = new HashMap<>();
        List<VisibleSet.Entry> visible = new ArrayList<>();
        // Last candidate wins per key, matching VisibleSet merge expectations
        // is avoided: duplicate keys are a caller bug, fail loudly.
        Set<SectionKey> seen = new HashSet<>();
        for (Candidate c : candidates) {
            if (!seen.add(c.key()))
                throw new IllegalArgumentException("duplicate candidate " + c.key());
            long distSq = c.key().distanceSqTo(camX, camY, camZ);
            Reason r;
            if (c.quadCount() == 0 || (c.layerMask() & VisibleSet.ALL_LAYERS) == 0) r = Reason.EMPTY;
            else if (distSq > maxDistanceSq) r = Reason.OUT_OF_RANGE;
            else if (planes.stream().anyMatch(p -> p.boxOutside(c.box()))) r = Reason.FRUSTUM;
            else if (reachable != null && !reachable.contains(c.key())) r = Reason.OCCLUDED;
            else r = Reason.VISIBLE;
            counts.merge(r, 1, Integer::sum);
            byKey.put(c.key(), r);
            if (r == Reason.VISIBLE)
                visible.add(new VisibleSet.Entry(c.key(), c.layerMask(), c.quadCount(), distSq));
        }
        return new Report(VisibleSet.of(visible), Map.copyOf(counts),
                Map.copyOf(byKey), candidates.size());
    }
}
