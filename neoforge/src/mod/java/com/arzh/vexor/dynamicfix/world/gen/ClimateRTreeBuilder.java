package com.arzh.vexor.dynamicfix.world.gen;

import com.mojang.datafixers.util.Pair;
import net.minecraft.world.level.biome.Climate;

import java.util.Arrays;
import java.util.List;

/**
 * Builds the same climate R-tree vanilla would, but without vanilla's
 * repeated sorting and list churn: leaves are ranked once per axis, axis
 * orders come from stable counting passes over those ranks, and bucket
 * bounds are scanned directly from flat arrays. Tie-breaking matches
 * vanilla throughout (lowest axis wins, stable orderings), so the resulting
 * tree shape and child order are identical.
 */
public final class ClimateRTreeBuilder<T> {
    private static final int AXES = 7;
    private static final int FANOUT = 6;
    /** Midpoint ranges narrower than this get a direct rank lookup table. */
    private static final int RANK_TABLE_LIMIT = 1 << 16;

    /** Everything tracked for one climate axis, indexed by leaf id. */
    private static final class Axis {
        final long[] boxMin;
        final long[] boxMax;
        final long[] midpoint;
        long lowestMidpoint = Long.MAX_VALUE;
        long highestMidpoint = Long.MIN_VALUE;
        long overallMin = Long.MAX_VALUE;
        long overallMax = Long.MIN_VALUE;
        int[] rank;
        int[] rankStarts;
        int[] rankTable;
        int[] sortedIds;

        Axis(int leafCount) {
            this.boxMin = new long[leafCount];
            this.boxMax = new long[leafCount];
            this.midpoint = new long[leafCount];
        }

        void record(int leaf, long min, long max) {
            long mid = (min + max) / 2L;
            boxMin[leaf] = min;
            boxMax[leaf] = max;
            midpoint[leaf] = mid;
            lowestMidpoint = Math.min(lowestMidpoint, mid);
            highestMidpoint = Math.max(highestMidpoint, mid);
            overallMin = Math.min(overallMin, min);
            overallMax = Math.max(overallMax, max);
        }
    }

    private final int leafCount;
    private final Climate.RTree.Leaf<T>[] leaves;
    private final Axis[] axes = new Axis[AXES];
    /** Per leaf, sum of absolute midpoints; orders small nodes as vanilla does. */
    private final long[] absoluteMidpointSum;
    private final int[] bucketOfLeaf;
    private final int[] partitionScratch;

    @SuppressWarnings("unchecked")
    private ClimateRTreeBuilder(List<Pair<Climate.ParameterPoint, T>> points) {
        this.leafCount = points.size();
        this.leaves = new Climate.RTree.Leaf[leafCount];
        this.absoluteMidpointSum = new long[leafCount];
        this.bucketOfLeaf = new int[leafCount];
        this.partitionScratch = new int[leafCount];
        for (int axis = 0; axis < AXES; axis++) {
            axes[axis] = new Axis(leafCount);
        }
        for (int leaf = 0; leaf < leafCount; leaf++) {
            addLeaf(leaf, points.get(leaf));
        }
        for (Axis axis : axes) {
            rankMidpoints(axis);
        }
        orderLeavesPerAxis();
    }

    public static <T> Climate.RTree.Node<T> build(List<Pair<Climate.ParameterPoint, T>> points) {
        ClimateRTreeBuilder<T> builder = new ClimateRTreeBuilder<>(points);
        int count = points.size();
        if (count == 1) {
            return builder.leaves[0];
        }
        long[] rootBounds = builder.rootBounds();
        if (count <= FANOUT) {
            int[] identity = new int[count];
            Arrays.setAll(identity, i -> i);
            return builder.smallNode(identity, 0, count, rootBounds, 0);
        }
        return builder.subtree(0, count, rootBounds, 0);
    }

    /** Bounds layout used throughout: AXES minimums followed by AXES maximums. */
    private long[] rootBounds() {
        long[] bounds = new long[AXES * 2];
        for (int axis = 0; axis < AXES; axis++) {
            bounds[axis] = axes[axis].overallMin;
            bounds[AXES + axis] = axes[axis].overallMax;
        }
        return bounds;
    }

    private void addLeaf(int leaf, Pair<Climate.ParameterPoint, T> entry) {
        Climate.ParameterPoint point = entry.getFirst();
        leaves[leaf] = new Climate.RTree.Leaf<>(point, entry.getSecond());
        Climate.Parameter[] ranges = {
                point.temperature(), point.humidity(), point.continentalness(),
                point.erosion(), point.depth(), point.weirdness()};
        for (int axis = 0; axis < ranges.length; axis++) {
            axes[axis].record(leaf, ranges[axis].min(), ranges[axis].max());
        }
        axes[AXES - 1].record(leaf, point.offset(), point.offset());
        long sum = 0;
        for (Axis axis : axes) {
            sum += Math.abs(axis.midpoint[leaf]);
        }
        absoluteMidpointSum[leaf] = sum;
    }

    // ------------------------------------------------------------------
    // Ranking midpoints per axis
    // ------------------------------------------------------------------

    private void rankMidpoints(Axis axis) {
        axis.rank = new int[leafCount];
        long[] distinct = axis.highestMidpoint - axis.lowestMidpoint < RANK_TABLE_LIMIT
                ? distinctViaTable(axis)
                : distinctViaSort(axis);
        axis.rankStarts = new int[distinct.length];
        for (int leaf = 0; leaf < leafCount; leaf++) {
            int rank = axis.rankTable != null
                    ? axis.rankTable[(int) (axis.midpoint[leaf] - axis.lowestMidpoint)] - 1
                    : Arrays.binarySearch(distinct, axis.midpoint[leaf]);
            axis.rank[leaf] = rank;
            axis.rankStarts[rank]++;
        }
        int runningTotal = 0;
        for (int rank = 0; rank < axis.rankStarts.length; rank++) {
            int inRank = axis.rankStarts[rank];
            axis.rankStarts[rank] = runningTotal;
            runningTotal += inRank;
        }
    }

    /** Collects distinct midpoints through a presence table, then ranks them sorted. */
    private long[] distinctViaTable(Axis axis) {
        axis.rankTable = new int[(int) (axis.highestMidpoint - axis.lowestMidpoint) + 1];
        long[] distinct = new long[16];
        int distinctCount = 0;
        for (int leaf = 0; leaf < leafCount; leaf++) {
            int slot = (int) (axis.midpoint[leaf] - axis.lowestMidpoint);
            if (axis.rankTable[slot] == 0) {
                axis.rankTable[slot] = -1;
                if (distinctCount == distinct.length) {
                    distinct = Arrays.copyOf(distinct, distinctCount * 2);
                }
                distinct[distinctCount++] = axis.midpoint[leaf];
            }
        }
        Arrays.sort(distinct, 0, distinctCount);
        for (int rank = 0; rank < distinctCount; rank++) {
            axis.rankTable[(int) (distinct[rank] - axis.lowestMidpoint)] = rank + 1;
        }
        return Arrays.copyOf(distinct, distinctCount);
    }

    private long[] distinctViaSort(Axis axis) {
        long[] sorted = axis.midpoint.clone();
        Arrays.sort(sorted);
        int distinctCount = 0;
        for (long value : sorted) {
            if (distinctCount == 0 || value != sorted[distinctCount - 1]) {
                sorted[distinctCount++] = value;
            }
        }
        return Arrays.copyOf(sorted, distinctCount);
    }

    // ------------------------------------------------------------------
    // Axis orderings via stable counting passes
    // ------------------------------------------------------------------

    private void orderLeavesPerAxis() {
        int[] order = new int[leafCount];
        Arrays.setAll(order, i -> i);
        // Least significant axis first, so axis 0 ends up the primary key and
        // later axes break ties in order.
        for (int axis = AXES - 1; axis >= 0; axis--) {
            order = countingPass(order, axes[axis]);
        }
        axes[0].sortedIds = order;
        // Each remaining axis order is one stable pass over the next axis's.
        for (int axis = AXES - 1; axis >= 1; axis--) {
            axes[axis].sortedIds = countingPass(axes[(axis + 1) % AXES].sortedIds, axes[axis]);
        }
    }

    private int[] countingPass(int[] source, Axis axis) {
        int[] nextSlot = axis.rankStarts.clone();
        int[] destination = new int[leafCount];
        for (int leaf : source) {
            destination[nextSlot[axis.rank[leaf]]++] = leaf;
        }
        return destination;
    }

    // ------------------------------------------------------------------
    // Tree construction
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private Climate.RTree.Node<T> subtree(int from, int to, long[] bounds, int incomingAxis) {
        int count = to - from;
        if (count <= FANOUT) {
            return smallNode(axes[incomingAxis].sortedIds, from, to, bounds, 0);
        }
        // Vanilla's bucket sizing, floating point included, reproduced exactly.
        int bucketSize = (int) Math.pow(FANOUT,
                Math.floor(Math.log((double) count - 0.01D) / Math.log(FANOUT)));
        int bucketCount = (count + bucketSize - 1) / bucketSize;

        int bestAxis = -1;
        long bestCost = Long.MAX_VALUE;
        long[] bestBucketBounds = null;
        long[] candidateBounds = new long[bucketCount * AXES * 2];
        for (int axis = 0; axis < AXES; axis++) {
            long cost = measureBuckets(axes[axis].sortedIds, from, to,
                    bucketSize, bucketCount, candidateBounds, bounds);
            if (cost < bestCost) { // strict: lowest axis wins ties
                bestCost = cost;
                bestAxis = axis;
                bestBucketBounds = candidateBounds.clone();
            }
        }

        int[] bucketOrder = new int[bucketCount];
        Arrays.setAll(bucketOrder, i -> i);
        sortBuckets(bucketOrder, bestBucketBounds, bestAxis);

        Climate.RTree.Node<T>[] children = new Climate.RTree.Node[bucketCount];
        int[] bestOrder = axes[bestAxis].sortedIds;
        if (bucketSize <= FANOUT) {
            for (int i = 0; i < bucketCount; i++) {
                int bucket = bucketOrder[i];
                int start = from + bucket * bucketSize;
                children[i] = smallNode(bestOrder, start, Math.min(to, start + bucketSize),
                        bestBucketBounds, bucket * AXES * 2);
            }
        } else {
            int[] bucketStarts = partitionIntoBuckets(from, to, bucketSize, bucketCount, bucketOrder, bestOrder);
            for (int i = 0; i < bucketCount; i++) {
                int bucket = bucketOrder[i];
                int start = bucketStarts[bucket];
                int size = bucketLeafCount(from, to, bucketSize, bucket);
                children[i] = size == 1
                        ? leaves[axes[0].sortedIds[start]]
                        : subtree(start, start + size,
                                Arrays.copyOfRange(bestBucketBounds, bucket * AXES * 2, (bucket + 1) * AXES * 2),
                                bestAxis);
            }
        }
        return new Climate.RTree.SubTree<>(parametersOf(bounds, 0), Arrays.asList(children));
    }

    private static int bucketLeafCount(int from, int to, int bucketSize, int bucket) {
        return Math.min(to, from + (bucket + 1) * bucketSize) - (from + bucket * bucketSize);
    }

    /**
     * Rearranges every axis order so each bucket's leaves occupy one
     * contiguous segment, buckets laid out in final order. Returns the
     * segment start per bucket.
     */
    private int[] partitionIntoBuckets(int from, int to, int bucketSize, int bucketCount,
                                       int[] bucketOrder, int[] bestOrder) {
        int[] bucketStarts = new int[bucketCount];
        int offset = from;
        for (int bucket : bucketOrder) {
            bucketStarts[bucket] = offset;
            offset += bucketLeafCount(from, to, bucketSize, bucket);
        }
        int bucket = 0;
        for (int i = from; i < to; bucket++) {
            int end = Math.min(to, i + bucketSize);
            while (i < end) {
                bucketOfLeaf[bestOrder[i++]] = bucket;
            }
        }
        for (Axis axis : axes) {
            int[] nextSlot = bucketStarts.clone();
            for (int i = from; i < to; i++) {
                int leaf = axis.sortedIds[i];
                partitionScratch[nextSlot[bucketOfLeaf[leaf]]++] = leaf;
            }
            System.arraycopy(partitionScratch, from, axis.sortedIds, from, to - from);
        }
        return bucketStarts;
    }

    /** Node of at most FANOUT leaves, ordered by absolute midpoint sum (stable). */
    @SuppressWarnings("unchecked")
    private Climate.RTree.Node<T> smallNode(int[] order, int from, int to, long[] bounds, int boundsAt) {
        int count = to - from;
        if (count == 1) {
            return leaves[order[from]];
        }
        int[] ids = Arrays.copyOfRange(order, from, to);
        for (int i = 1; i < count; i++) {
            int leaf = ids[i];
            int j = i - 1;
            while (j >= 0 && absoluteMidpointSum[ids[j]] > absoluteMidpointSum[leaf]) {
                ids[j + 1] = ids[j];
                j--;
            }
            ids[j + 1] = leaf;
        }
        Climate.RTree.Node<T>[] children = new Climate.RTree.Node[count];
        for (int i = 0; i < count; i++) {
            children[i] = leaves[ids[i]];
        }
        return new Climate.RTree.SubTree<>(parametersOf(bounds, boundsAt), Arrays.asList(children));
    }

    /**
     * Fills {@code bucketBounds} with each bucket's box and returns the total
     * box extent across buckets and axes, the cost vanilla minimises.
     */
    private long measureBuckets(int[] order, int from, int to, int bucketSize, int bucketCount,
                                long[] bucketBounds, long[] nodeBounds) {
        long totalExtent = 0;
        for (int bucket = 0; bucket < bucketCount; bucket++) {
            int start = from + bucket * bucketSize;
            int end = Math.min(to, start + bucketSize);
            int out = bucket * AXES * 2;
            for (int axis = 0; axis < AXES; axis++) {
                long min = extreme(order, start, end, axes[axis].boxMin, nodeBounds[axis], true);
                long max = extreme(order, start, end, axes[axis].boxMax, nodeBounds[AXES + axis], false);
                bucketBounds[out + axis] = min;
                bucketBounds[out + AXES + axis] = max;
                totalExtent += Math.abs(max - min);
            }
        }
        return totalExtent;
    }

    /** Minimum (or maximum) box edge in a slice, stopping at the node's own edge. */
    private static long extreme(int[] order, int start, int end, long[] values, long limit, boolean minimum) {
        long best = minimum ? Long.MAX_VALUE : Long.MIN_VALUE;
        for (int i = start; i < end; i++) {
            long value = values[order[i]];
            if (minimum ? value < best : value > best) {
                best = value;
                if (best == limit) {
                    break;
                }
            }
        }
        return best;
    }

    private static List<Climate.Parameter> parametersOf(long[] bounds, int offset) {
        Climate.Parameter[] parameters = new Climate.Parameter[AXES];
        for (int axis = 0; axis < AXES; axis++) {
            parameters[axis] = new Climate.Parameter(bounds[offset + axis], bounds[offset + AXES + axis]);
        }
        return Arrays.asList(parameters);
    }

    /** Stable bucket ordering by absolute box midpoints, axes cyclically from {@code firstAxis}. */
    private static void sortBuckets(int[] bucketOrder, long[] bucketBounds, int firstAxis) {
        for (int i = 1; i < bucketOrder.length; i++) {
            int bucket = bucketOrder[i];
            int j = i - 1;
            while (j >= 0 && compareBuckets(bucketOrder[j], bucket, bucketBounds, firstAxis) > 0) {
                bucketOrder[j + 1] = bucketOrder[j];
                j--;
            }
            bucketOrder[j + 1] = bucket;
        }
    }

    private static int compareBuckets(int left, int right, long[] bucketBounds, int firstAxis) {
        int leftBase = left * AXES * 2;
        int rightBase = right * AXES * 2;
        for (int step = 0; step < AXES; step++) {
            int axis = firstAxis + step;
            if (axis >= AXES) {
                axis -= AXES;
            }
            long leftMid = Math.abs((bucketBounds[leftBase + axis]
                    + bucketBounds[leftBase + AXES + axis]) / 2L);
            long rightMid = Math.abs((bucketBounds[rightBase + axis]
                    + bucketBounds[rightBase + AXES + axis]) / 2L);
            int comparison = Long.compare(leftMid, rightMid);
            if (comparison != 0) {
                return comparison;
            }
        }
        return 0;
    }
}
