package com.arzh.vexor.client.render.blend;

import java.util.Arrays;
import java.util.Objects;

/**
 * Orders translucent quads far-to-near by centroid depth, for correct alpha
 * compositing. Algorithm: stable least-significant-digit radix sort over the
 * 32 bits of each depth key — four 8-bit counting passes, O(n) time, no
 * comparisons, no recursion, and no input-dependent worst case.
 *
 * <p>Stability is a requirement, not a nicety: quads at exactly equal depth
 * keep their input order, so re-sorting an unchanged scene reproduces the
 * same draw order and does not flicker.
 *
 * <p>Known limitation (see docs/design/blend.md): ordering is by one scalar
 * per quad, so intersecting translucent quads, and very large quads whose
 * depth varies across their surface, can composite in the wrong order. This
 * is the accepted trade-off for a linear, allocation-light sort.
 *
 * <p>Instances hold reusable scratch buffers and are not thread-safe; use
 * one per render thread.
 */
public final class DepthKeySorter {

    /** Radix width: 8 bits per pass, 4 passes cover a 32-bit key. */
    private static final int BITS_PER_PASS = 8;
    private static final int BUCKETS = 1 << BITS_PER_PASS;
    private static final int BUCKET_MASK = BUCKETS - 1;
    private static final int PASSES = 32 / BITS_PER_PASS;

    private int[] order = new int[0];
    private int[] scratch = new int[0];
    private int[] keys = new int[0];
    private final int[] counts = new int[BUCKETS];

    /**
     * Sorts {@code quads} far-to-near as seen from {@code pose}.
     *
     * @return a permutation of {@code 0..quads.length-1}: draw
     *         {@code quads[result[0]]} first (farthest), and so on. The array
     *         is owned by this sorter and overwritten by the next call;
     *         copy it if it must outlive that. Only the first
     *         {@code quads.length} entries are meaningful — use
     *         {@link #sortFarToNearCopy} if an exact-length array is needed.
     */
    public int[] sortFarToNear(QuadDepthKey[] quads, CameraPose pose) {
        Objects.requireNonNull(quads, "quads");
        Objects.requireNonNull(pose, "pose");
        int n = quads.length;
        ensureCapacity(n);
        CameraPose unit = pose.normalised();
        for (int i = 0; i < n; i++) {
            QuadDepthKey quad = Objects.requireNonNull(quads[i], "quads[" + i + "]");
            keys[i] = descendingSortableBits(quad.depthFrom(unit));
            order[i] = i;
        }
        radixSort(n);
        return order;
    }

    /** Like {@link #sortFarToNear} but returns an exact-length copy. */
    public int[] sortFarToNearCopy(QuadDepthKey[] quads, CameraPose pose) {
        int[] result = sortFarToNear(quads, pose);
        return Arrays.copyOf(result, quads.length);
    }

    /**
     * Maps a float depth to an int whose unsigned ascending order is the
     * float's descending order, so a plain ascending radix sort yields
     * far-to-near. Standard trick: for positive floats set the sign bit, for
     * negative floats invert every bit — the result orders like the float
     * when compared as an unsigned int (which is how radix passes compare
     * it, byte by byte). Inverting once more reverses the order. NaN cannot
     * occur: centroids and poses are validated finite, and the projection of
     * finite values is finite at Minecraft world scales.
     */
    private static int descendingSortableBits(float depth) {
        int bits = Float.floatToRawIntBits(depth);
        int ascending = bits ^ ((bits >> 31) | 0x80000000);
        return ~ascending;
    }

    /** Stable LSD radix sort of {@code order[0..n)} by {@code keys}. */
    private void radixSort(int n) {
        int[] source = order;
        int[] target = scratch;
        for (int pass = 0; pass < PASSES; pass++) {
            int shift = pass * BITS_PER_PASS;
            Arrays.fill(counts, 0);
            for (int i = 0; i < n; i++) {
                counts[(keys[source[i]] >>> shift) & BUCKET_MASK]++;
            }
            int running = 0;
            for (int bucket = 0; bucket < BUCKETS; bucket++) {
                int count = counts[bucket];
                counts[bucket] = running;
                running += count;
            }
            // Forward scatter with running offsets is what makes each pass,
            // and therefore the whole sort, stable.
            for (int i = 0; i < n; i++) {
                int index = source[i];
                target[counts[(keys[index] >>> shift) & BUCKET_MASK]++] = index;
            }
            int[] swap = source;
            source = target;
            target = swap;
        }
        // PASSES is even, so the result is back in `order`. Guard anyway so
        // a future change to BITS_PER_PASS cannot silently break the contract.
        if (source != order) {
            System.arraycopy(source, 0, order, 0, n);
        }
    }

    private void ensureCapacity(int n) {
        if (order.length < n) {
            // Geometric growth: amortised O(1) per quad across repeated sorts.
            int capacity = Math.max(n, order.length + (order.length >> 1) + 16);
            order = new int[capacity];
            scratch = new int[capacity];
            keys = new int[capacity];
        }
    }
}
