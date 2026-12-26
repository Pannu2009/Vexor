package com.arzh.vexor.client.render.draw;

import java.nio.ByteBuffer;

/**
 * The only doorway from VEXOR draw code to OpenGL. Names are VEXOR's own;
 * the mapping to GL calls lives in the platform implementation (LWJGL),
 * which is an integration task — see docs/design/draw.md gaps. Everything
 * above this interface is pure logic and unit-tests against a fake.
 *
 * <p>Buffer handles and fence tokens are opaque ints owned by the bridge;
 * 0 is never a valid handle/token.
 */
public interface GlBridge {

    /** Creates a GPU buffer of {@code capacityBytes}, initially undefined. */
    int makeBuffer(int capacityBytes);

    /** Releases a buffer created by {@link #makeBuffer}. */
    void dropBuffer(int buffer);

    /**
     * Copies {@code source.remaining()} bytes into {@code buffer} at
     * {@code destinationOffset}. Implementations must not retain the buffer.
     */
    void writeBuffer(int buffer, int destinationOffset, ByteBuffer source);

    /**
     * Issues a fence for work submitted so far and returns its token.
     * The token completes when the GPU has finished that work.
     */
    int issueFence();

    /** True once the fence token's GPU work has completed. Non-blocking. */
    boolean fenceDone(int fenceToken);

    /** Releases a fence token. Safe to call after it completes. */
    void dropFence(int fenceToken);

    /**
     * Draws {@code quadCount} quads from {@code vertexBuffer} starting at
     * {@code firstVertex}, using the shared quad index pattern
     * (two triangles per quad, vertices in 0,1,2 / 0,2,3 order).
     * The caller binds shader, texture and state before calling.
     */
    void drawQuads(int vertexBuffer, int firstVertex, int quadCount);
}
