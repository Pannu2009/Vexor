package com.arzh.vexor.client.render.blend;

import java.util.Arrays;
import java.util.Random;

/**
 * Standalone tests for the blend core. No test framework dependency: run
 * with {@code java} after compiling main+test sources; exits non-zero and
 * prints the failing check on failure.
 */
public final class BlendTests {

    private static int checks;

    public static void main(String[] args) {
        farToNearOrder();
        stabilityForEqualDepths();
        behindCameraSortsLast();
        localCoordinatesUntouchedBySection();
        triggerBehaviour();
        largeInputStaysLinearish();
        System.out.println("BlendTests: all " + checks + " checks passed");
    }

    private static QuadDepthKey quad(int id, int sx, int sy, int sz,
                                     float lx, float ly, float lz) {
        return new QuadDepthKey(id, sx, sy, sz, lx, ly, lz);
    }

    private static void farToNearOrder() {
        // Camera at origin looking down +Z. Quads at increasing depth,
        // deliberately shuffled, spanning two sections.
        CameraPose pose = new CameraPose(0, 0, 0, 0, 0, 1);
        QuadDepthKey[] quads = {
                quad(0, 0, 0, 0, 8, 8, 4),    // depth 4
                quad(1, 0, 0, 1, 8, 8, 8),    // depth 24
                quad(2, 0, 0, 0, 8, 8, 12),   // depth 12
                quad(3, 0, 0, 2, 8, 8, 0),    // depth 32
                quad(4, 0, 0, 0, 8, 8, 1),    // depth 1
        };
        int[] order = new DepthKeySorter().sortFarToNearCopy(quads, pose);
        check(Arrays.equals(order, new int[]{3, 1, 2, 0, 4}),
                "far-to-near order, got " + Arrays.toString(order));

        // Empty and single inputs are valid.
        DepthKeySorter sorter = new DepthKeySorter();
        check(sorter.sortFarToNearCopy(new QuadDepthKey[0], pose).length == 0,
                "empty input");
        check(Arrays.equals(
                        sorter.sortFarToNearCopy(new QuadDepthKey[]{quads[0]}, pose),
                        new int[]{0}),
                "single input");
    }

    private static void stabilityForEqualDepths() {
        CameraPose pose = new CameraPose(0, 0, 0, 0, 0, 1);
        // Five quads at identical depth, interleaved with nearer/farther ones.
        QuadDepthKey[] quads = {
                quad(0, 0, 0, 0, 2, 8, 10),
                quad(1, 0, 0, 0, 8, 8, 20),
                quad(2, 0, 0, 0, 4, 8, 10),
                quad(3, 0, 0, 0, 6, 8, 10),
                quad(4, 0, 0, 0, 8, 8, 2),
                quad(5, 0, 0, 0, 10, 8, 10),
                quad(6, 0, 0, 0, 12, 8, 10),
        };
        DepthKeySorter sorter = new DepthKeySorter();
        int[] first = sorter.sortFarToNearCopy(quads, pose);
        check(Arrays.equals(first, new int[]{1, 0, 2, 3, 5, 6, 4}),
                "equal depths keep input order, got " + Arrays.toString(first));
        // Re-sorting the same scene reproduces the identical order (no flicker).
        int[] second = sorter.sortFarToNearCopy(quads, pose);
        check(Arrays.equals(first, second), "re-sort is deterministic");
    }

    private static void behindCameraSortsLast() {
        CameraPose pose = new CameraPose(8, 8, 8, 0, 0, 1);
        QuadDepthKey[] quads = {
                quad(0, 0, 0, -1, 8, 8, 8),   // behind: depth -8
                quad(1, 0, 0, 0, 8, 8, 12),   // in front: depth 4
                quad(2, 0, 0, -2, 8, 8, 8),   // further behind: depth -24
        };
        int[] order = new DepthKeySorter().sortFarToNearCopy(quads, pose);
        check(Arrays.equals(order, new int[]{1, 0, 2}),
                "negative depths sort after positive, got " + Arrays.toString(order));
    }

    private static void localCoordinatesUntouchedBySection() {
        // Same local centroid in a near and a far section: depth differs by
        // exactly the section offset, local values are unchanged.
        CameraPose pose = new CameraPose(0, 0, 0, 0, 0, 1);
        QuadDepthKey near = quad(0, 0, 0, 0, 3, 5, 7);
        QuadDepthKey far = quad(1, 0, 0, 1000, 3, 5, 7);
        check(far.depthFrom(pose) - near.depthFrom(pose) == 1000f * 16f,
                "depth offset equals section offset");
        check(far.localX() == 3f && far.localY() == 5f && far.localZ() == 7f,
                "local centroid unchanged");
    }

    private static void triggerBehaviour() {
        ResortPolicy policy = new ResortPolicy();
        CameraPose start = new CameraPose(8, 8, 8, 0, 0, 1);
        check(policy.resortDue(start), "due before first sort");
        policy.recordSort(start);
        check(!policy.resortDue(start), "not due at same pose");

        // Small move inside the section, no turn: not due.
        check(!policy.resortDue(new CameraPose(9, 8, 9, 0, 0, 1)),
                "small drift not due");
        // Drift beyond a quarter section (4 blocks), same section: due.
        check(policy.resortDue(new CameraPose(8, 8, 13, 0, 0, 1)),
                "drift past bound due");
        // Crossing into the next section, however small the step: due.
        policy.recordSort(new CameraPose(8, 8, 15.9, 0, 0, 1));
        check(policy.resortDue(new CameraPose(8, 8, 16.1, 0, 0, 1)),
                "section crossing due");
        // Negative coordinates: section -1 vs section 0 boundary at 0.
        policy.recordSort(new CameraPose(8, 8, -0.1, 0, 0, 1));
        check(policy.resortDue(new CameraPose(8, 8, 0.1, 0, 0, 1)),
                "negative section crossing due");

        // Turn below the derived bound (~1.79 deg): not due. Above: due.
        policy.recordSort(start);
        double small = Math.toRadians(1.0);
        check(!policy.resortDue(new CameraPose(8, 8, 8,
                        Math.sin(small), 0, Math.cos(small))),
                "1 degree turn not due");
        double large = Math.toRadians(5.0);
        check(policy.resortDue(new CameraPose(8, 8, 8,
                        Math.sin(large), 0, Math.cos(large))),
                "5 degree turn due");
        // Looking the opposite way is always due.
        check(policy.resortDue(new CameraPose(8, 8, 8, 0, 0, -1)),
                "reversed view due");

        policy.reset();
        check(policy.resortDue(start), "due after reset");
    }

    private static void largeInputStaysLinearish() {
        // 200k quads: a quadratic algorithm would take orders of magnitude
        // longer than the generous bound below; radix sort is milliseconds.
        int n = 200_000;
        Random random = new Random(42L);
        QuadDepthKey[] quads = new QuadDepthKey[n];
        for (int i = 0; i < n; i++) {
            quads[i] = quad(i,
                    random.nextInt(33) - 16,
                    random.nextInt(9) - 4,
                    random.nextInt(33) - 16,
                    random.nextFloat() * 16f,
                    random.nextFloat() * 16f,
                    random.nextFloat() * 16f);
        }
        CameraPose pose = new CameraPose(0, 64, 0, 0.3, -0.2, 1);
        DepthKeySorter sorter = new DepthKeySorter();
        sorter.sortFarToNear(quads, pose); // warm up buffers/JIT
        long started = System.nanoTime();
        int[] order = sorter.sortFarToNearCopy(quads, pose);
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;

        check(order.length == n, "large sort length");
        boolean[] seen = new boolean[n];
        CameraPose unit = pose.normalised();
        float previousDepth = Float.POSITIVE_INFINITY;
        for (int index : order) {
            check(!seen[index], "permutation has no duplicates");
            seen[index] = true;
            float depth = quads[index].depthFrom(unit);
            check(depth <= previousDepth,
                    "depths non-increasing along draw order");
            previousDepth = depth;
        }
        check(elapsedMillis < 5_000L,
                "200k quads sorted in " + elapsedMillis + " ms (bound 5000)");
        System.out.println("BlendTests: 200k-quad sort took "
                + elapsedMillis + " ms");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
