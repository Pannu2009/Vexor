package com.arzh.vexor.chronicx.gpu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A fixed-capacity byte arena for one GPU buffer, managed entirely on the CPU.
 *
 * <p>The arena does not own any GPU resource. It only decides <em>where</em> inside
 * a buffer of {@link #capacity()} bytes each sub-allocation lives, so the caller can
 * bind one large buffer and hand out offsets into it instead of creating many small
 * buffers. Pair it with {@link UploadQueue} to move bytes into those offsets and
 * {@link DrawBatch} to describe draws that read from them.
 *
 * <h2>Design</h2>
 * <ul>
 *   <li><b>Free list, sorted by offset.</b> Free space is a list of disjoint
 *       {@code [offset, offset + size)} blocks kept in ascending offset order.
 *       Sorted order makes neighbour lookup during {@link #free(Allocation)}
 *       a binary search and makes coalescing a local operation.</li>
 *   <li><b>Best-fit allocation.</b> {@link #allocate(long, long)} scans the free
 *       list and picks the smallest block that can satisfy the request once
 *       alignment padding is accounted for. Best-fit costs O(free blocks) per
 *       allocation, same as first-fit, but tends to leave large blocks intact
 *       for large requests, which matters when a few big meshes share an arena
 *       with many small ones.</li>
 *   <li><b>Coalescing on free.</b> A freed block is merged with an adjacent free
 *       block on either side immediately, so the free list never contains two
 *       neighbouring blocks. This is what lets a fully-freed arena return to a
 *       single block instead of a pile of fragments.</li>
 *   <li><b>Alignment padding stays free.</b> If aligning a block's start wastes
 *       a few bytes at its head, those bytes remain a (small) free block rather
 *       than being charged to the allocation, and coalescing reclaims them when
 *       the allocation is freed.</li>
 *   <li><b>Sliver absorption.</b> If splitting a block would leave a tail smaller
 *       than {@code minSplitSize}, the whole block is handed out and the extra
 *       bytes are reported through {@link Allocation#allocatedSize()} (the caller
 *       asked for {@link Allocation#requestedSize()}). Tiny unusable slivers are
 *       worse than a few wasted bytes inside an allocation.</li>
 *   <li><b>Generations.</b> {@link #reset()} bumps a generation counter. Handles
 *       from an older generation are stale and freeing one is an error, which
 *       catches use-after-reset bugs instead of silently corrupting the free list.</li>
 * </ul>
 *
 * <p>Failure mode: {@link #allocate(long, long)} returns {@code null} when no free
 * block fits, because "arena full, grow or evict something" is a normal control-flow
 * path for a buffer manager, not an exceptional one. Use
 * {@link #allocateOrThrow(long, long)} if the caller prefers an exception.
 *
 * <p>Not thread-safe. Confine an arena to one thread (typically the render thread)
 * or synchronize externally.
 */
public final class BufferArena {

    /** A handle to one live sub-allocation. Immutable; identity matters. */
    public static final class Allocation {
        private final BufferArena owner;
        private final long id;
        private final long generation;
        private final long offset;
        private final long requestedSize;
        private final long allocatedSize;
        private final long alignment;

        private Allocation(BufferArena owner, long id, long generation, long offset,
                           long requestedSize, long allocatedSize, long alignment) {
            this.owner = owner;
            this.id = id;
            this.generation = generation;
            this.offset = offset;
            this.requestedSize = requestedSize;
            this.allocatedSize = allocatedSize;
            this.alignment = alignment;
        }

        /** Unique within the owning arena, monotonically increasing. */
        public long id() {
            return id;
        }

        /** Byte offset of this allocation inside the arena's buffer. */
        public long offset() {
            return offset;
        }

        /** Bytes the caller asked for. */
        public long requestedSize() {
            return requestedSize;
        }

        /**
         * Bytes actually reserved, {@code >= requestedSize}. Larger when a
         * too-small tail sliver was absorbed into this allocation.
         */
        public long allocatedSize() {
            return allocatedSize;
        }

        /** Alignment the offset is guaranteed to satisfy. */
        public long alignment() {
            return alignment;
        }

        /** First byte offset after this allocation. */
        public long endOffset() {
            return offset + allocatedSize;
        }

        @Override
        public String toString() {
            return "Allocation{id=" + id + ", offset=" + offset
                    + ", requested=" + requestedSize + ", allocated=" + allocatedSize
                    + ", alignment=" + alignment + "}";
        }
    }

    /** Point-in-time snapshot of arena occupancy. */
    public static final class Stats {
        public final long capacity;
        /** Sum of {@code allocatedSize} over live allocations. */
        public final long usedBytes;
        /** Sum of {@code requestedSize} over live allocations. */
        public final long requestedBytes;
        public final long freeBytes;
        public final int liveAllocations;
        public final int freeBlocks;
        public final long largestFreeBlock;

        private Stats(long capacity, long usedBytes, long requestedBytes, long freeBytes,
                      int liveAllocations, int freeBlocks, long largestFreeBlock) {
            this.capacity = capacity;
            this.usedBytes = usedBytes;
            this.requestedBytes = requestedBytes;
            this.freeBytes = freeBytes;
            this.liveAllocations = liveAllocations;
            this.freeBlocks = freeBlocks;
            this.largestFreeBlock = largestFreeBlock;
        }

        /**
         * 0.0 when all free space is one block, approaching 1.0 when free space
         * is scattered into pieces much smaller than the total. Defined as 0.0
         * when nothing is free.
         */
        public double fragmentation() {
            if (freeBytes == 0L) {
                return 0.0;
            }
            return 1.0 - (double) largestFreeBlock / (double) freeBytes;
        }

        public double utilization() {
            return capacity == 0L ? 0.0 : (double) usedBytes / (double) capacity;
        }

        @Override
        public String toString() {
            return "Stats{capacity=" + capacity + ", used=" + usedBytes
                    + ", requested=" + requestedBytes + ", free=" + freeBytes
                    + ", live=" + liveAllocations + ", freeBlocks=" + freeBlocks
                    + ", largestFree=" + largestFreeBlock
                    + ", fragmentation=" + fragmentation() + "}";
        }
    }

    /** One run of free bytes. Mutable so coalescing can extend in place. */
    private static final class FreeBlock {
        long offset;
        long size;

        FreeBlock(long offset, long size) {
            this.offset = offset;
            this.size = size;
        }

        long end() {
            return offset + size;
        }
    }

    private final long capacity;
    private final long defaultAlignment;
    private final long minSplitSize;

    /** Free blocks, ascending by offset, never adjacent to each other. */
    private final ArrayList<FreeBlock> freeBlocks = new ArrayList<FreeBlock>();
    /** Live allocations by id, for double-free / stale-handle detection. */
    private final Map<Long, Allocation> live = new HashMap<Long, Allocation>();

    private long nextId = 1L;
    private long generation = 0L;
    private long usedBytes = 0L;
    private long requestedBytes = 0L;

    /**
     * @param capacity         total bytes in the underlying buffer, must be &gt; 0
     * @param defaultAlignment alignment used by {@link #allocate(long)};
     *                         must be a power of two
     * @param minSplitSize     smallest tail worth splitting off as its own free
     *                         block; smaller tails are absorbed into the allocation.
     *                         Must be &gt;= 1. A reasonable value is the smallest
     *                         allocation the caller ever makes.
     */
    public BufferArena(long capacity, long defaultAlignment, long minSplitSize) {
        if (capacity <= 0L) {
            throw new IllegalArgumentException("capacity must be > 0, got " + capacity);
        }
        requirePowerOfTwo(defaultAlignment, "defaultAlignment");
        if (minSplitSize < 1L) {
            throw new IllegalArgumentException("minSplitSize must be >= 1, got " + minSplitSize);
        }
        this.capacity = capacity;
        this.defaultAlignment = defaultAlignment;
        this.minSplitSize = minSplitSize;
        freeBlocks.add(new FreeBlock(0L, capacity));
    }

    /** Convenience: 16-byte default alignment, 16-byte minimum split. */
    public BufferArena(long capacity) {
        this(capacity, 16L, 16L);
    }

    public long capacity() {
        return capacity;
    }

    public long defaultAlignment() {
        return defaultAlignment;
    }

    /** Allocate with the arena's default alignment. Returns null if nothing fits. */
    public Allocation allocate(long size) {
        return allocate(size, defaultAlignment);
    }

    /**
     * Allocate {@code size} bytes at an offset divisible by {@code alignment}
     * (a power of two), using best-fit over the free list.
     *
     * @return the allocation, or {@code null} if no free block can satisfy the
     *         request (including when {@code size > capacity})
     */
    public Allocation allocate(long size, long alignment) {
        if (size <= 0L) {
            throw new IllegalArgumentException("size must be > 0, got " + size);
        }
        requirePowerOfTwo(alignment, "alignment");
        if (size > capacity) {
            return null;
        }

        // Best-fit: smallest block that fits after alignment padding.
        int bestIndex = -1;
        long bestAlignedOffset = 0L;
        long bestBlockSize = Long.MAX_VALUE;
        for (int i = 0; i < freeBlocks.size(); i++) {
            FreeBlock block = freeBlocks.get(i);
            long aligned = alignUp(block.offset, alignment);
            long padding = aligned - block.offset;
            if (padding > block.size || size > block.size - padding) {
                continue;
            }
            if (block.size < bestBlockSize) {
                bestBlockSize = block.size;
                bestIndex = i;
                bestAlignedOffset = aligned;
                if (block.size == padding + size) {
                    break; // exact fit, cannot do better
                }
            }
        }
        if (bestIndex < 0) {
            return null;
        }

        FreeBlock chosen = freeBlocks.remove(bestIndex);
        long padding = bestAlignedOffset - chosen.offset;
        long tailStart = bestAlignedOffset + size;
        long tailSize = chosen.end() - tailStart;

        long allocatedSize;
        if (tailSize > 0L && tailSize < minSplitSize) {
            allocatedSize = size + tailSize; // absorb the sliver
            tailSize = 0L;
        } else {
            allocatedSize = size;
        }

        // Re-insert head padding and/or tail, keeping the list sorted by offset.
        // Both belong at bestIndex: head first, then tail.
        int insertAt = bestIndex;
        if (padding > 0L) {
            freeBlocks.add(insertAt++, new FreeBlock(chosen.offset, padding));
        }
        if (tailSize > 0L) {
            freeBlocks.add(insertAt, new FreeBlock(tailStart, tailSize));
        }

        Allocation allocation = new Allocation(this, nextId++, generation,
                bestAlignedOffset, size, allocatedSize, alignment);
        live.put(allocation.id(), allocation);
        usedBytes += allocatedSize;
        requestedBytes += size;
        return allocation;
    }

    /** Like {@link #allocate(long, long)} but throws instead of returning null. */
    public Allocation allocateOrThrow(long size, long alignment) {
        Allocation allocation = allocate(size, alignment);
        if (allocation == null) {
            throw new IllegalStateException("arena out of space: requested " + size
                    + " bytes (alignment " + alignment + "), " + stats());
        }
        return allocation;
    }

    /** True if an allocation of {@code size} at {@code alignment} would succeed now. */
    public boolean canAllocate(long size, long alignment) {
        if (size <= 0L) {
            throw new IllegalArgumentException("size must be > 0, got " + size);
        }
        requirePowerOfTwo(alignment, "alignment");
        if (size > capacity) {
            return false;
        }
        for (int i = 0; i < freeBlocks.size(); i++) {
            FreeBlock block = freeBlocks.get(i);
            long padding = alignUp(block.offset, alignment) - block.offset;
            if (padding <= block.size && size <= block.size - padding) {
                return true;
            }
        }
        return false;
    }

    /**
     * Return an allocation's bytes to the free list, coalescing with any
     * adjacent free blocks.
     *
     * @throws IllegalArgumentException if the handle belongs to another arena
     * @throws IllegalStateException    if the handle was already freed, or was
     *                                  invalidated by {@link #reset()}
     */
    public void free(Allocation allocation) {
        if (allocation == null) {
            throw new NullPointerException("allocation");
        }
        if (allocation.owner != this) {
            throw new IllegalArgumentException("allocation belongs to a different arena: "
                    + allocation);
        }
        if (allocation.generation != generation || live.remove(allocation.id()) == null) {
            throw new IllegalStateException("allocation is not live (double free or stale "
                    + "after reset): " + allocation);
        }
        usedBytes -= allocation.allocatedSize;
        requestedBytes -= allocation.requestedSize;
        insertFreeCoalescing(allocation.offset, allocation.allocatedSize);
    }

    /**
     * Drop every allocation at once and return to a single free block.
     * All outstanding handles become stale; freeing one afterwards throws.
     * This is the fast path for per-frame arenas (upload staging, transient
     * geometry) where individual frees are pointless bookkeeping.
     */
    public void reset() {
        live.clear();
        freeBlocks.clear();
        freeBlocks.add(new FreeBlock(0L, capacity));
        usedBytes = 0L;
        requestedBytes = 0L;
        generation++;
    }

    public boolean isLive(Allocation allocation) {
        return allocation != null
                && allocation.owner == this
                && allocation.generation == generation
                && live.containsKey(allocation.id());
    }

    public Stats stats() {
        long free = 0L;
        long largest = 0L;
        for (int i = 0; i < freeBlocks.size(); i++) {
            FreeBlock block = freeBlocks.get(i);
            free += block.size;
            if (block.size > largest) {
                largest = block.size;
            }
        }
        return new Stats(capacity, usedBytes, requestedBytes, free,
                live.size(), freeBlocks.size(), largest);
    }

    /**
     * Verify internal invariants: free blocks sorted, disjoint, non-adjacent,
     * inside capacity; live allocations disjoint from each other and from free
     * blocks; used + free == capacity. Throws {@link AssertionError} describing
     * the first violation. Intended for tests and debug builds; O(n log n).
     */
    public void validateInvariants() {
        long freeTotal = 0L;
        for (int i = 0; i < freeBlocks.size(); i++) {
            FreeBlock block = freeBlocks.get(i);
            if (block.size <= 0L) {
                throw new AssertionError("free block with non-positive size at index " + i);
            }
            if (block.offset < 0L || block.end() > capacity) {
                throw new AssertionError("free block outside capacity: [" + block.offset
                        + ", " + block.end() + ") capacity=" + capacity);
            }
            if (i > 0) {
                FreeBlock prev = freeBlocks.get(i - 1);
                if (prev.end() > block.offset) {
                    throw new AssertionError("free blocks overlap or unsorted at index " + i);
                }
                if (prev.end() == block.offset) {
                    throw new AssertionError("adjacent free blocks not coalesced at index " + i);
                }
            }
            freeTotal += block.size;
        }
        if (freeTotal + usedBytes != capacity) {
            throw new AssertionError("free (" + freeTotal + ") + used (" + usedBytes
                    + ") != capacity (" + capacity + ")");
        }

        List<Allocation> allocations = new ArrayList<Allocation>(live.values());
        Collections.sort(allocations, new Comparator<Allocation>() {
            @Override
            public int compare(Allocation a, Allocation b) {
                return Long.compare(a.offset, b.offset);
            }
        });
        long liveTotal = 0L;
        for (int i = 0; i < allocations.size(); i++) {
            Allocation a = allocations.get(i);
            if (a.offset < 0L || a.endOffset() > capacity) {
                throw new AssertionError("allocation outside capacity: " + a);
            }
            if (a.offset % a.alignment != 0L) {
                throw new AssertionError("allocation offset violates its alignment: " + a);
            }
            if (i > 0 && allocations.get(i - 1).endOffset() > a.offset) {
                throw new AssertionError("live allocations overlap: "
                        + allocations.get(i - 1) + " and " + a);
            }
            for (int j = 0; j < freeBlocks.size(); j++) {
                FreeBlock block = freeBlocks.get(j);
                if (a.offset < block.end() && block.offset < a.endOffset()) {
                    throw new AssertionError("allocation overlaps free block: " + a
                            + " vs [" + block.offset + ", " + block.end() + ")");
                }
            }
            liveTotal += a.allocatedSize;
        }
        if (liveTotal != usedBytes) {
            throw new AssertionError("sum of live allocatedSize (" + liveTotal
                    + ") != usedBytes (" + usedBytes + ")");
        }
    }

    /** Insert [offset, offset+size) into the sorted free list, merging neighbours. */
    private void insertFreeCoalescing(long offset, long size) {
        // Binary search for the first free block starting after offset.
        int lo = 0;
        int hi = freeBlocks.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (freeBlocks.get(mid).offset <= offset) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        int insertAt = lo;

        long mergedOffset = offset;
        long mergedSize = size;

        // Merge with previous block if it ends exactly where we start.
        if (insertAt > 0) {
            FreeBlock prev = freeBlocks.get(insertAt - 1);
            if (prev.end() == offset) {
                mergedOffset = prev.offset;
                mergedSize += prev.size;
                freeBlocks.remove(insertAt - 1);
                insertAt--;
            }
        }
        // Merge with next block if it starts exactly where we end.
        if (insertAt < freeBlocks.size()) {
            FreeBlock next = freeBlocks.get(insertAt);
            if (mergedOffset + mergedSize == next.offset) {
                mergedSize += next.size;
                freeBlocks.remove(insertAt);
            }
        }
        freeBlocks.add(insertAt, new FreeBlock(mergedOffset, mergedSize));
    }

    static long alignUp(long value, long alignment) {
        // alignment is a power of two (validated by callers).
        return (value + alignment - 1L) & ~(alignment - 1L);
    }

    private static void requirePowerOfTwo(long value, String name) {
        if (value <= 0L || (value & (value - 1L)) != 0L) {
            throw new IllegalArgumentException(name + " must be a power of two, got " + value);
        }
    }
}
