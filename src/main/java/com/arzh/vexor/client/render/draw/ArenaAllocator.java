package com.arzh.vexor.client.render.draw;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Buddy allocator over a fixed byte arena (typically one GPU buffer).
 *
 * <p>Strategy, chosen here: capacity is a power of two; every allocation is
 * rounded up to a power-of-two block, minimum {@link #MIN_BLOCK_BYTES}.
 * Freeing coalesces with the buddy block when both are free, which bounds
 * fragmentation and makes leaks detectable (used bytes return to exactly
 * zero when everything is freed). Allocation failure returns
 * {@link ArenaHandle#EMPTY} instead of throwing — the caller fails open to
 * vanilla rendering for that section.
 *
 * <p>Render-thread only; deliberately unsynchronised. Handles are values:
 * freeing the same handle twice, or a handle from another arena, is a
 * programming error and throws.
 */
public final class ArenaAllocator {

    /**
     * Smallest block: 256 bytes = 8 vertices = 2 quads at the 32-byte
     * stride. Terrain allocations are quad multiples, so smaller blocks
     * would only add bookkeeping.
     */
    public static final int MIN_BLOCK_BYTES = 256;

    private final int capacityBytes;
    private final int minOrder;   // log2(MIN_BLOCK_BYTES)
    private final int maxOrder;   // log2(capacityBytes)
    /** Free block offsets per order (order = log2 of block size). */
    private final Deque<Integer>[] freeByOrder;
    /** Live allocations: offset -> order. Also the double-free detector. */
    private final Map<Integer, Integer> liveByOffset = new HashMap<>();
    private long usedBytes;

    /** A byte range inside the arena. EMPTY means allocation failed. */
    public record ArenaHandle(int offsetBytes, int sizeBytes) {
        public static final ArenaHandle EMPTY = new ArenaHandle(-1, 0);

        public boolean isEmpty() {
            return offsetBytes < 0;
        }
    }

    @SuppressWarnings("unchecked")
    public ArenaAllocator(int capacityBytes) {
        if (capacityBytes < MIN_BLOCK_BYTES || (capacityBytes & (capacityBytes - 1)) != 0) {
            throw new IllegalArgumentException(
                    "capacity must be a power of two >= " + MIN_BLOCK_BYTES + ", got " + capacityBytes);
        }
        this.capacityBytes = capacityBytes;
        this.minOrder = Integer.numberOfTrailingZeros(MIN_BLOCK_BYTES);
        this.maxOrder = Integer.numberOfTrailingZeros(capacityBytes);
        this.freeByOrder = new Deque[maxOrder + 1];
        for (int order = minOrder; order <= maxOrder; order++) {
            freeByOrder[order] = new ArrayDeque<>();
        }
        freeByOrder[maxOrder].addLast(0);
    }

    /**
     * Allocates at least {@code requestedBytes}, rounded up to the next
     * power-of-two block. Returns EMPTY when no block fits (fail-open).
     */
    public ArenaHandle allocate(int requestedBytes) {
        if (requestedBytes <= 0) {
            throw new IllegalArgumentException("requestedBytes must be positive");
        }
        int order = orderFor(requestedBytes);
        if (order > maxOrder) {
            return ArenaHandle.EMPTY;
        }
        int foundOrder = order;
        while (foundOrder <= maxOrder && freeByOrder[foundOrder].isEmpty()) {
            foundOrder++;
        }
        if (foundOrder > maxOrder) {
            return ArenaHandle.EMPTY;
        }
        int offset = freeByOrder[foundOrder].pollFirst();
        // Split down to the requested order, parking each upper buddy as free.
        while (foundOrder > order) {
            foundOrder--;
            int buddyOffset = offset + (1 << foundOrder);
            freeByOrder[foundOrder].addLast(buddyOffset);
        }
        liveByOffset.put(offset, order);
        usedBytes += 1L << order;
        return new ArenaHandle(offset, 1 << order);
    }

    /** Frees a live handle, coalescing with its buddy while possible. */
    public void free(ArenaHandle handle) {
        if (handle == null || handle.isEmpty()) {
            throw new IllegalArgumentException("cannot free an empty handle");
        }
        Integer orderBoxed = liveByOffset.get(handle.offsetBytes());
        if (orderBoxed == null || (1 << orderBoxed) != handle.sizeBytes()) {
            throw new IllegalArgumentException("handle is not live in this arena: " + handle);
        }
        liveByOffset.remove(handle.offsetBytes());
        int order = orderBoxed;
        int offset = handle.offsetBytes();
        usedBytes -= 1L << order;
        while (order < maxOrder) {
            int buddyOffset = offset ^ (1 << order);
            if (!freeByOrder[order].remove(buddyOffset)) {
                break; // buddy still live or split; stop coalescing
            }
            offset = Math.min(offset, buddyOffset);
            order++;
        }
        freeByOrder[order].addLast(offset);
    }

    public int capacityBytes() {
        return capacityBytes;
    }

    /** Bytes currently handed out, including buddy rounding. */
    public long usedBytes() {
        return usedBytes;
    }

    public long freeBytes() {
        return capacityBytes - usedBytes;
    }

    /** Largest single allocation that would currently succeed, in bytes. */
    public int largestAllocatableBytes() {
        for (int order = maxOrder; order >= minOrder; order--) {
            if (!freeByOrder[order].isEmpty()) {
                return 1 << order;
            }
        }
        return 0;
    }

    private int orderFor(int requestedBytes) {
        int size = Math.max(MIN_BLOCK_BYTES, requestedBytes);
        int order = 32 - Integer.numberOfLeadingZeros(size - 1);
        return Math.max(minOrder, order);
    }
}
