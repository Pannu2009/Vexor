package com.arzh.vexor.chronictick.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection-level AABB helpers: bounding merges, lossless coalescing of
 * voxel-shape boxes, and overlap queries over lists.
 *
 * <p>All methods are static, never mutate their inputs, and return fresh
 * lists. Box counts in shape work are small, so the coalescing pass uses a
 * simple repeated-pair scan (O(n^3) worst case on tiny n) in exchange for
 * exact, easy-to-verify merge behaviour.
 */
public final class Aabbs {

    private Aabbs() {
    }

    /**
     * Smallest box containing every input box.
     *
     * @throws IllegalArgumentException if {@code boxes} is empty
     */
    public static Aabb boundingUnion(List<Aabb> boxes) {
        if (boxes.isEmpty()) {
            throw new IllegalArgumentException("boundingUnion of empty list");
        }
        Aabb result = boxes.get(0);
        for (int i = 1; i < boxes.size(); i++) {
            result = result.union(boxes.get(i));
        }
        return result;
    }

    public static double totalVolume(List<Aabb> boxes) {
        double total = 0.0;
        for (Aabb box : boxes) {
            total += box.volume();
        }
        return total;
    }

    public static boolean anyOverlaps(List<Aabb> boxes, Aabb query) {
        for (Aabb box : boxes) {
            if (box.overlaps(query)) {
                return true;
            }
        }
        return false;
    }

    /** Index of the first box strictly overlapping {@code query}, or -1. */
    public static int firstOverlappingIndex(List<Aabb> boxes, Aabb query) {
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).overlaps(query)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Greedily merges every pair of boxes whose bounding union adds no
     * empty space (see {@link Aabb#mergesLosslesslyWith}), repeating until
     * no pair qualifies. The covered region is preserved exactly, so this
     * is safe for simplifying collision/outline shapes: a row of touching
     * unit cubes collapses to one long box, an L-shape stays two boxes.
     *
     * <p>Result order follows first-merge order and is not sorted.
     */
    public static List<Aabb> coalesceLossless(List<Aabb> boxes) {
        List<Aabb> work = new ArrayList<>(boxes);
        boolean merged = true;
        while (merged) {
            merged = false;
            outer:
            for (int i = 0; i < work.size(); i++) {
                for (int j = i + 1; j < work.size(); j++) {
                    Aabb a = work.get(i);
                    Aabb b = work.get(j);
                    if (a.mergesLosslesslyWith(b)) {
                        work.set(i, a.union(b));
                        work.remove(j);
                        merged = true;
                        break outer;
                    }
                }
            }
        }
        return work;
    }

    /**
     * Removes boxes fully contained inside another box in the list.
     * Exact duplicates collapse to one copy.
     */
    public static List<Aabb> removeContained(List<Aabb> boxes) {
        List<Aabb> out = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            Aabb candidate = boxes.get(i);
            boolean contained = false;
            for (int j = 0; j < boxes.size(); j++) {
                if (i == j) {
                    continue;
                }
                Aabb other = boxes.get(j);
                // For equal boxes keep only the first copy.
                if (other.contains(candidate)
                        && (other.volume() > candidate.volume() || j < i)) {
                    contained = true;
                    break;
                }
            }
            if (!contained) {
                out.add(candidate);
            }
        }
        return out;
    }
}
