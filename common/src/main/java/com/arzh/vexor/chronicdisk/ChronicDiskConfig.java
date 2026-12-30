package com.arzh.vexor.chronicdisk;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Limits for one ChronicDisk cache root. {@code maxBytes} bounds the whole
 * cache (least-recently-used entries are evicted to fit); a single entry
 * larger than {@code maxEntryBytes} — or than the whole budget — is refused
 * outright instead of flushing everything else.
 */
public record ChronicDiskConfig(Path root, long maxBytes, long maxEntryBytes) {

    public static final long DEFAULT_MAX_BYTES = 256L * 1024 * 1024;
    public static final long DEFAULT_MAX_ENTRY_BYTES = 64L * 1024 * 1024;

    public ChronicDiskConfig {
        Objects.requireNonNull(root, "root");
        if (maxBytes < 1024) {
            throw new IllegalArgumentException("maxBytes too small: " + maxBytes);
        }
        if (maxEntryBytes < 1 || maxEntryBytes > maxBytes) {
            throw new IllegalArgumentException(
                    "maxEntryBytes must be in [1, maxBytes]: " + maxEntryBytes);
        }
    }

    public static ChronicDiskConfig of(Path root, long maxBytes) {
        return new ChronicDiskConfig(root, maxBytes, Math.min(DEFAULT_MAX_ENTRY_BYTES, maxBytes));
    }

    public static ChronicDiskConfig defaults(Path root) {
        return new ChronicDiskConfig(root, DEFAULT_MAX_BYTES, DEFAULT_MAX_ENTRY_BYTES);
    }
}
