package com.arzh.vexor.client.render.draw;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * The shared quad index pattern: quad {@code q} uses relative vertices
 * {@code 4q+0, 4q+1, 4q+2} and {@code 4q+0, 4q+2, 4q+3} — two triangles
 * sharing the 0–2 diagonal, matching the vertex order the encoder and
 * {@link GlBridge#drawQuads} document. Indices are relative; the draw call
 * supplies the section's first vertex as the base vertex, so one index
 * buffer serves every section in the arena.
 */
public final class QuadIndexPattern {

    private QuadIndexPattern() {
    }

    /** Index value at pattern position {@code index} (0-based, 6 per quad). */
    public static int indexAt(int index) {
        if (index < 0) {
            throw new IllegalArgumentException("index must be >= 0, got " + index);
        }
        int quad = index / BufferLedger.INDICES_PER_QUAD;
        int corner = index % BufferLedger.INDICES_PER_QUAD;
        int base = quad * 4;
        return switch (corner) {
            case 0 -> base;
            case 1 -> base + 1;
            case 2 -> base + 2;
            case 3 -> base;
            case 4 -> base + 2;
            default -> base + 3;
        };
    }

    /**
     * Fills a fresh little-endian direct buffer with the pattern for
     * {@code quadCount} quads, ready for a single buffer upload. Direct
     * because LWJGL buffer uploads require it; little-endian because index
     * data is read by the GPU in host order on the supported platforms
     * (same documented assumption as the vertex layout).
     */
    public static ByteBuffer buildIndexBytes(int quadCount) {
        if (quadCount <= 0) {
            throw new IllegalArgumentException("quadCount must be positive, got " + quadCount);
        }
        int indexCount = Math.multiplyExact(quadCount, BufferLedger.INDICES_PER_QUAD);
        ByteBuffer bytes = ByteBuffer
                .allocateDirect(indexCount * BufferLedger.INDEX_BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        IntBuffer indices = bytes.asIntBuffer();
        for (int i = 0; i < indexCount; i++) {
            indices.put(i, indexAt(i));
        }
        bytes.position(0).limit(bytes.capacity());
        return bytes;
    }
}
