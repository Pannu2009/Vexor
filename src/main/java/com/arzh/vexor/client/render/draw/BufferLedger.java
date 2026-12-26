package com.arzh.vexor.client.render.draw;

/**
 * Pure accounting and growth policy for GPU buffers, separated from the
 * LWJGL implementation so the arithmetic unit-tests without a GL context.
 * The bridge reports what it actually did (allocations, uploads, orphans,
 * draws); the ledger never estimates.
 *
 * <p>Growth policy: geometric doubling. Re-specifying a GPU buffer
 * (orphaning) costs a fresh allocation driver-side, so capacity must grow
 * rarely; doubling bounds total regrow cost to O(final size) while wasting
 * at most half the final allocation. Index capacity is counted in quads
 * because the shared index pattern is per-quad.
 */
public final class BufferLedger {

    /**
     * First index-buffer capacity, in quads. 1,024 quads = 6,144 u32
     * indices = 24 KiB: enough for small render distances without a regrow,
     * small enough that the waste is negligible if never grown.
     */
    public static final int INITIAL_INDEX_QUADS = 1024;

    /** Indices per quad in the shared pattern: two triangles. */
    public static final int INDICES_PER_QUAD = 6;

    /** Bytes per index. u32 because an arena easily exceeds 65,535 vertices. */
    public static final int INDEX_BYTES = 4;

    private int vertexCapacityBytes;
    private int indexCapacityQuads;
    private long uploadCalls;
    private long bytesUploaded;
    private long orphanCount;
    private long drawCalls;
    private long quadsDrawn;

    /**
     * Capacity the index buffer must have to draw {@code quadCount} quads in
     * one call: current capacity if it already fits, otherwise the smallest
     * doubling of it (from {@link #INITIAL_INDEX_QUADS}) that fits.
     */
    public int indexCapacityFor(int quadCount) {
        if (quadCount < 0) {
            throw new IllegalArgumentException("quadCount must be >= 0, got " + quadCount);
        }
        int capacity = Math.max(indexCapacityQuads, INITIAL_INDEX_QUADS);
        while (capacity < quadCount) {
            capacity = Math.multiplyExact(capacity, 2);
        }
        return capacity;
    }

    /** True if drawing {@code quadCount} quads requires growing the EBO. */
    public boolean indexGrowthNeeded(int quadCount) {
        return quadCount > indexCapacityQuads;
    }

    /**
     * Upload strategy for writing {@code byteCount} bytes into a buffer of
     * {@code capacityBytes}: a whole-buffer rewrite orphans first (fresh
     * driver storage, no stall on in-flight reads); a partial write goes
     * straight through sub-data, because orphaning would destroy the bytes
     * outside the written range — other sections live there.
     */
    public boolean shouldOrphanBeforeWrite(int capacityBytes, int byteCount) {
        if (capacityBytes <= 0 || byteCount <= 0) {
            throw new IllegalArgumentException(
                    "capacity/byteCount must be positive: " + capacityBytes + "/" + byteCount);
        }
        return byteCount >= capacityBytes;
    }

    public void recordVertexCapacity(int capacityBytes) {
        if (capacityBytes < 0) {
            throw new IllegalArgumentException("capacityBytes must be >= 0");
        }
        this.vertexCapacityBytes = capacityBytes;
    }

    public void recordIndexCapacity(int capacityQuads) {
        if (capacityQuads < 0) {
            throw new IllegalArgumentException("capacityQuads must be >= 0");
        }
        this.indexCapacityQuads = capacityQuads;
    }

    public void recordUpload(int byteCount, boolean orphaned) {
        if (byteCount < 0) {
            throw new IllegalArgumentException("byteCount must be >= 0");
        }
        uploadCalls++;
        bytesUploaded += byteCount;
        if (orphaned) {
            orphanCount++;
        }
    }

    public void recordOrphan() {
        orphanCount++;
    }

    public void recordDraw(int quadCount) {
        if (quadCount < 0) {
            throw new IllegalArgumentException("quadCount must be >= 0");
        }
        drawCalls++;
        quadsDrawn += quadCount;
    }

    public int vertexCapacityBytes() {
        return vertexCapacityBytes;
    }

    public int indexCapacityQuads() {
        return indexCapacityQuads;
    }

    public int indexCapacityBytes() {
        return Math.multiplyExact(indexCapacityQuads, INDICES_PER_QUAD * INDEX_BYTES);
    }

    public long uploadCalls() {
        return uploadCalls;
    }

    public long bytesUploaded() {
        return bytesUploaded;
    }

    public long orphanCount() {
        return orphanCount;
    }

    public long drawCalls() {
        return drawCalls;
    }

    public long quadsDrawn() {
        return quadsDrawn;
    }
}
