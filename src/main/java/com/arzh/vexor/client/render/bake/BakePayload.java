package com.arzh.vexor.client.render.bake;

import java.util.Objects;

/**
 * Opaque mesher output carried back to the render side: the TRANSPORT
 * payload. Bake does not interpret the bytes; vertex layout belongs to
 * the draw module. Ownership of {@code vertexBytes} transfers to the
 * receiver — the mesher must not retain or mutate it after returning.
 *
 * <p>Not the same thing as {@code vault.MeshPayload} (the STORED
 * payload: defensive copies, index bytes, byte accounting). The host
 * converts transport -> stored exactly once, via
 * {@code MeshPayload.adopt}, which takes ownership without copying.
 * There is no third payload type; the overlay's {@code vault.StoredMesh}
 * duplicate was skipped at merge and must not be reintroduced.
 */
public record BakePayload(byte[] vertexBytes, int quadCount) {

    public BakePayload {
        Objects.requireNonNull(vertexBytes, "vertexBytes");
        if (quadCount < 0) {
            throw new IllegalArgumentException("quadCount < 0");
        }
    }

    public static BakePayload empty() {
        return new BakePayload(new byte[0], 0);
    }
}
