package com.arzh.vexor.client.render.draw;

/**
 * A GL-side failure: shader compile/link error (message carries the driver
 * info log), a non-zero {@code glGetError} at a checked point, or resource
 * creation failure. Thrown by bridge implementations, caught by
 * {@link TerrainDrawLoop}, which trips the {@link GlFailureGate} and falls
 * back to vanilla. It must never escape into the game loop.
 */
public final class GlDrawException extends RuntimeException {

    public GlDrawException(String message) {
        super(message);
    }

    public GlDrawException(String message, Throwable cause) {
        super(message, cause);
    }
}
