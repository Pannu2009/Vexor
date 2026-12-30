package com.arzh.vexor.chronicstore;

import java.util.Objects;

/**
 * Handle to one deduplicated immutable blob. Identity is the content hash
 * (SHA-256 of kind + bytes); the generation distinguishes this incarnation
 * of the blob from a later re-created one with the same content, so a stale
 * handle is detected instead of silently aliasing new data.
 */
public record BlobHandle(String blobId, long generation, ResourceKind kind, int byteSize) {

    public BlobHandle {
        Objects.requireNonNull(blobId, "blobId");
        Objects.requireNonNull(kind, "kind");
        if (generation < 1) {
            throw new IllegalArgumentException("generation must be >= 1");
        }
        if (byteSize < 0) {
            throw new IllegalArgumentException("byteSize must be >= 0");
        }
    }
}
