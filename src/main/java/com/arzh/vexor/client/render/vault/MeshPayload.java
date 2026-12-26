package com.arzh.vexor.client.render.vault;

import java.util.Objects;

/**
 * Immutable CPU-side mesh data for one chunk section: the STORED payload,
 * held by the vault and consumed by the draw module. (Transport from the
 * bake workers is {@code bake.BakePayload}; the host converts once via
 * {@link #adopt}. No third payload type exists — the overlay duplicate
 * {@code StoredMesh} was skipped at merge.)
 *
 * <p>Vertex coordinates inside {@code packedVertices} are model-local (see
 * the coordinate rule in ARCHITECTURE.md); a payload carries no section
 * origin. Arrays are defensively copied on construction and only exposed as
 * copies or read-only views of length, so a payload reference stays valid
 * after the vault lock is released and across threads.
 */
public final class MeshPayload {

    private final byte[] packedVertices;
    private final byte[] packedIndices;
    private final int quadCount;

    /**
     * @param packedVertices vertex bytes in the draw module's layout
     * @param packedIndices  index bytes (may be empty for non-indexed draws)
     * @param quadCount      number of quads represented, for statistics
     */
    public MeshPayload(byte[] packedVertices, byte[] packedIndices, int quadCount) {
        this(packedVertices, packedIndices, quadCount, false);
    }

    /**
     * Take ownership of already-private arrays WITHOUT copying: the
     * transport-to-stored conversion for bake output, whose ownership
     * already transferred to the receiver. The caller must not retain or
     * mutate either array after this call. Use the constructor instead
     * whenever the caller keeps a reference.
     */
    public static MeshPayload adopt(byte[] packedVertices, byte[] packedIndices,
                                    int quadCount) {
        return new MeshPayload(packedVertices, packedIndices, quadCount, true);
    }

    private MeshPayload(byte[] packedVertices, byte[] packedIndices,
                        int quadCount, boolean adoptArrays) {
        Objects.requireNonNull(packedVertices, "packedVertices");
        Objects.requireNonNull(packedIndices, "packedIndices");
        if (quadCount < 0) {
            throw new IllegalArgumentException("quadCount must be >= 0: " + quadCount);
        }
        this.packedVertices = adoptArrays ? packedVertices : packedVertices.clone();
        this.packedIndices = adoptArrays ? packedIndices : packedIndices.clone();
        this.quadCount = quadCount;
    }

    /** Copy of the packed vertex bytes; caller may mutate the result. */
    public byte[] packedVertices() {
        return packedVertices.clone();
    }

    /** Copy of the packed index bytes; caller may mutate the result. */
    public byte[] packedIndices() {
        return packedIndices.clone();
    }

    public int quadCount() {
        return quadCount;
    }

    /**
     * Real bytes held by this payload: the sum of the actual array lengths.
     * This is the figure the {@link MemoryLedger} accounts; no estimated
     * per-section constants are used anywhere in the vault.
     */
    public long byteSize() {
        return (long) packedVertices.length + packedIndices.length;
    }

    public boolean isEmpty() {
        return quadCount == 0 && packedVertices.length == 0;
    }
}
