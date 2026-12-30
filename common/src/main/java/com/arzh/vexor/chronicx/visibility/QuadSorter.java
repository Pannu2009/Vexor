package com.arzh.vexor.chronicx.visibility;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Back-to-front (painter's algorithm) ordering of translucent quads.
 *
 * <p>Farthest quad first, so nearer translucent surfaces blend over farther
 * ones. Distances are compared squared, avoiding a square root per quad;
 * squared distance is monotonic in distance for non-negative values, so the
 * order is identical.
 *
 * <p>The sort is a stable merge sort over an index array: quads at equal
 * distance keep their input order (no flicker between frames when the
 * camera is still), the caller's geometry is never moved, and no boxing is
 * involved. Merge sort is chosen over quicksort precisely for stability,
 * and over radix sort because quad counts per section are usually modest;
 * at very large counts a radix pass over the distance bits would be the
 * next step.
 */
public final class QuadSorter {

    private QuadSorter() {
    }

    /**
     * Indices into {@code quads} ordered farthest-first from the camera.
     * The input array is not modified.
     */
    public static int[] sortIndicesBackToFront(TranslucentQuad[] quads,
                                               double camX, double camY, double camZ) {
        Objects.requireNonNull(quads, "quads");
        int n = quads.length;
        double[] distances = new double[n];
        int[] indices = new int[n];
        for (int i = 0; i < n; i++) {
            distances[i] = Objects.requireNonNull(quads[i], "quads[" + i + "]")
                    .distanceSquaredTo(camX, camY, camZ);
            indices[i] = i;
        }
        if (n > 1) {
            mergeSort(indices, new int[n], distances, 0, n);
        }
        return indices;
    }

    /** New list of the quads ordered farthest-first; input is not modified. */
    public static List<TranslucentQuad> sortedBackToFront(List<TranslucentQuad> quads,
                                                          double camX, double camY, double camZ) {
        Objects.requireNonNull(quads, "quads");
        TranslucentQuad[] array = quads.toArray(new TranslucentQuad[0]);
        int[] order = sortIndicesBackToFront(array, camX, camY, camZ);
        List<TranslucentQuad> sorted = new ArrayList<>(array.length);
        for (int index : order) {
            sorted.add(array[index]);
        }
        return sorted;
    }

    /** Sorts {@code quads} in place, farthest first, stably. */
    public static void sortBackToFront(List<TranslucentQuad> quads,
                                       double camX, double camY, double camZ) {
        Objects.requireNonNull(quads, "quads");
        List<TranslucentQuad> sorted = sortedBackToFront(quads, camX, camY, camZ);
        for (int i = 0; i < sorted.size(); i++) {
            quads.set(i, sorted.get(i));
        }
    }

    /** True if the list is already farthest-first (equal distances allowed). */
    public static boolean isSortedBackToFront(List<TranslucentQuad> quads,
                                              double camX, double camY, double camZ) {
        Objects.requireNonNull(quads, "quads");
        double previous = Double.POSITIVE_INFINITY;
        for (TranslucentQuad quad : quads) {
            double distance = quad.distanceSquaredTo(camX, camY, camZ);
            if (distance > previous) {
                return false;
            }
            previous = distance;
        }
        return true;
    }

    /**
     * Stable merge sort of {@code indices[lo..hi)} by descending
     * {@code distances[index]}. Taking the left element on ties is what
     * makes it stable.
     */
    private static void mergeSort(int[] indices, int[] scratch, double[] distances,
                                  int lo, int hi) {
        if (hi - lo < 2) {
            return;
        }
        int mid = (lo + hi) >>> 1;
        mergeSort(indices, scratch, distances, lo, mid);
        mergeSort(indices, scratch, distances, mid, hi);

        int i = lo;
        int j = mid;
        int k = lo;
        while (i < mid && j < hi) {
            if (distances[indices[i]] >= distances[indices[j]]) {
                scratch[k++] = indices[i++];
            } else {
                scratch[k++] = indices[j++];
            }
        }
        while (i < mid) {
            scratch[k++] = indices[i++];
        }
        while (j < hi) {
            scratch[k++] = indices[j++];
        }
        System.arraycopy(scratch, lo, indices, lo, hi - lo);
    }
}
