package com.arzh.vexor.client.render.bake;

import java.util.Objects;

/**
 * Opaque mesher output carried back to the render side. Bake does not
 * interpret the bytes; vertex layout belongs to the draw module.
 * Ownership of {@code vertexBytes} transfers to the receiver — the mesher
 * must not retain or mutate it after returning.
 */
public record MeshPayload(byte[] vertexBytes, int quadCount) {

    public MeshPayload {
        Objects.requireNonNull(vertexBytes, "vertexBytes");
        if (quadCount < 0) {
            throw new IllegalArgumentException("quadCount < 0");
        }
    }

    public static MeshPayload empty() {
        return new MeshPayload(new byte[0], 0);
    }
}
