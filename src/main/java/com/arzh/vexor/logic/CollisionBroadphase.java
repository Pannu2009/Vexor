package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sweep-and-prune broadphase (textbook method) over closed AABBs. Output is
 * exactly the brute-force overlapping-pair set, so narrowphase input is
 * identical to the unoptimised path. Touching faces count as overlap.
 */
public final class CollisionBroadphase {
    public record Aabb(double minX, double minY, double minZ,
                       double maxX, double maxY, double maxZ) {
        public Aabb {
            if (minX > maxX || minY > maxY || minZ > maxZ) {
                throw new IllegalArgumentException("min must not exceed max");
            }
        }
        boolean overlaps(Aabb o) {
            return minX <= o.maxX && o.minX <= maxX
                && minY <= o.maxY && o.minY <= maxY
                && minZ <= o.maxZ && o.minZ <= maxZ;
        }
    }

    /** Index pair, first &lt; second. */
    public record Pair(int first, int second) {}

    private final LogicGate gate = new LogicGate(true);
    public LogicGate gate() { return gate; }

    public List<Pair> overlappingPairs(List<Aabb> boxes) {
        List<Pair> out = new ArrayList<>();
        int n = boxes.size();
        if (!gate.isEnabled()) { // fail-open brute force, same answer
            for (int i = 0; i < n; i++)
                for (int j = i + 1; j < n; j++)
                    if (boxes.get(i).overlaps(boxes.get(j))) out.add(new Pair(i, j));
            return out;
        }
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Double.compare(boxes.get(a).minX(), boxes.get(b).minX()));
        List<Integer> active = new ArrayList<>();
        for (int idx : order) {
            Aabb cur = boxes.get(idx);
            active.removeIf(other -> boxes.get(other).maxX() < cur.minX());
            for (int other : active) {
                if (boxes.get(other).overlaps(cur)) {
                    out.add(new Pair(Math.min(other, idx), Math.max(other, idx)));
                }
            }
            active.add(idx);
        }
        gate.counters().countAllowed();
        return out;
    }
}
