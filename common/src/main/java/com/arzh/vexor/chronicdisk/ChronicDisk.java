package com.arzh.vexor.chronicdisk;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * ChronicDisk — the SSD layer for reusable derived data.
 *
 * Stores recomputable results (baked/converted/derived blobs) keyed by a
 * {@link CacheKey} fingerprint of their inputs, so an unchanged input is
 * loaded from disk instead of recomputed, and a changed input simply
 * misses. This is a cache, never a save: see {@link DerivedDataGuard}.
 * Losing every entry must always be safe — callers recompute on a miss.
 *
 * Guarantees:
 * <ul>
 *   <li>Atomic writes: temp file in the same directory, fsync, atomic
 *       rename. A crash mid-write leaves the old entry or nothing, never
 *       a torn entry under the final name.</li>
 *   <li>Checksum + format-version + fingerprint validation on every read.
 *       Corrupted, truncated, swapped or wrong-version data is a miss
 *       (and the bad file is deleted), never returned to the caller.</li>
 *   <li>Disk limit: after each write, least-recently-used entries are
 *       evicted until the cache fits its byte budget.</li>
 *   <li>Only {@code *.chrd} files under the marked cache root are ever
 *       deleted by cleanup; nothing outside the root is touched.</li>
 * </ul>
 *
 * File layout: magic "CHRD", format version, creation time, payload
 * length, SHA-256 of the key fingerprint, SHA-256 of the payload, payload.
 * Pure Java, no dependencies. Thread-safe.
 */
public final class ChronicDisk {

    static final int FORMAT_VERSION = 1;
    private static final byte[] MAGIC = {'C', 'H', 'R', 'D'};
    private static final int HEADER_BYTES = 4 + 4 + 8 + 4 + 32 + 32;
    private static final String ENTRY_SUFFIX = ".chrd";
    private static final String MARKER = ".chronicdisk-derived-only";

    private final ChronicDiskConfig config;
    private final Path root;

    private long hits;
    private long misses;
    private long corruptMisses;
    private long puts;
    private long evictions;
    private long bytesEvicted;

    public ChronicDisk(ChronicDiskConfig config) throws IOException {
        this.config = Objects.requireNonNull(config, "config");
        this.root = config.root().toAbsolutePath().normalize();
        DerivedDataGuard.checkRoot(root);
        if (Files.exists(root) && !Files.isDirectory(root)) {
            throw new IOException("cache root exists and is not a directory: " + root);
        }
        if (Files.isDirectory(root) && !Files.exists(root.resolve(MARKER))) {
            // Refuse to adopt a non-empty directory we did not create:
            // cleanup must never be able to delete someone else's files.
            try (Stream<Path> entries = Files.list(root)) {
                if (entries.findAny().isPresent()) {
                    throw new IOException(
                            "cache root is non-empty and not a ChronicDisk cache, refusing: " + root);
                }
            }
        }
        Files.createDirectories(root);
        Path marker = root.resolve(MARKER);
        if (!Files.exists(marker)) {
            Files.writeString(marker,
                    "ChronicDisk derived-data cache. Recomputable data only. "
                            + "Never world-save data. Safe to delete entirely.\n");
        }
        deleteOrphanTemps();
    }

    public Path root() {
        return root;
    }

    /** Path an entry lives at. Derived only from the fingerprint. */
    Path entryPath(CacheKey key) {
        String fp = key.fingerprint();
        return root.resolve(fp.substring(0, 2)).resolve(fp + ENTRY_SUFFIX);
    }

    /**
     * Store derived data. Replaces any previous entry for the key
     * atomically, then enforces the disk limit (evicting LRU entries,
     * never the entry just written).
     *
     * @throws IllegalArgumentException if the payload exceeds the entry
     *                                  or total budget
     */
    public synchronized void put(CacheKey key, byte[] payload) throws IOException {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(payload, "payload");
        if (payload.length > config.maxEntryBytes()
                || (long) payload.length + HEADER_BYTES > config.maxBytes()) {
            throw new IllegalArgumentException("entry of " + payload.length
                    + " bytes exceeds budget (maxEntry=" + config.maxEntryBytes()
                    + ", maxTotal=" + config.maxBytes() + ")");
        }
        Path target = entryPath(key);
        Files.createDirectories(target.getParent());
        ByteBuffer buffer = ByteBuffer.allocate(HEADER_BYTES + payload.length);
        buffer.put(MAGIC);
        buffer.putInt(FORMAT_VERSION);
        buffer.putLong(System.currentTimeMillis());
        buffer.putInt(payload.length);
        buffer.put(CacheKey.sha256(key.fingerprint().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        buffer.put(CacheKey.sha256(payload));
        buffer.put(payload);
        buffer.flip();

        Path temp = target.getParent().resolve(
                key.fingerprint() + ".tmp-" + UUID.randomUUID());
        try {
            try (FileChannel channel = FileChannel.open(temp,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            try {
                Files.move(temp, target,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        puts++;
        enforceLimitLocked(target);
    }

    /**
     * Load derived data. Empty on any miss: absent, corrupted, truncated,
     * wrong format version, or a file whose stored fingerprint does not
     * match the key. A bad file is deleted so the next write starts clean.
     */
    public synchronized Optional<byte[]> get(CacheKey key) {
        Objects.requireNonNull(key, "key");
        Path target = entryPath(key);
        byte[] raw;
        try {
            if (!Files.isRegularFile(target)) {
                misses++;
                return Optional.empty();
            }
            long size = Files.size(target);
            if (size < HEADER_BYTES || size > config.maxEntryBytes() + HEADER_BYTES) {
                return corruptMiss(target);
            }
            raw = Files.readAllBytes(target);
        } catch (IOException e) {
            misses++;
            return Optional.empty();
        }
        byte[] payload = validate(key, raw);
        if (payload == null) {
            return corruptMiss(target);
        }
        hits++;
        // Touch for LRU. Best effort; a failed touch only affects eviction order.
        try {
            Files.setLastModifiedTime(target,
                    java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // eviction order only
        }
        return Optional.of(payload);
    }

    /** Returns the payload, or null if any validation fails. */
    private byte[] validate(CacheKey key, byte[] raw) {
        ByteBuffer buffer = ByteBuffer.wrap(raw);
        byte[] magic = new byte[4];
        buffer.get(magic);
        if (!java.util.Arrays.equals(magic, MAGIC)) {
            return null;
        }
        int version = buffer.getInt();
        if (version != FORMAT_VERSION) {
            return null;
        }
        buffer.getLong(); // creation time, informational
        int payloadLength = buffer.getInt();
        if (payloadLength < 0 || raw.length != HEADER_BYTES + payloadLength) {
            return null;
        }
        byte[] storedFingerprintHash = new byte[32];
        buffer.get(storedFingerprintHash);
        byte[] expectedFingerprintHash = CacheKey.sha256(
                key.fingerprint().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!java.security.MessageDigest.isEqual(storedFingerprintHash, expectedFingerprintHash)) {
            return null;
        }
        byte[] storedChecksum = new byte[32];
        buffer.get(storedChecksum);
        byte[] payload = new byte[payloadLength];
        buffer.get(payload);
        if (!java.security.MessageDigest.isEqual(storedChecksum, CacheKey.sha256(payload))) {
            return null;
        }
        return payload;
    }

    private Optional<byte[]> corruptMiss(Path target) {
        corruptMisses++;
        misses++;
        try {
            Files.deleteIfExists(target);
        } catch (IOException ignored) {
            // A later put replaces it atomically anyway.
        }
        return Optional.empty();
    }

    public synchronized boolean remove(CacheKey key) {
        try {
            return Files.deleteIfExists(entryPath(key));
        } catch (IOException e) {
            return false;
        }
    }

    /** Delete every entry. Only {@code *.chrd} files under the root. */
    public synchronized int clear() throws IOException {
        int removed = 0;
        for (Path entry : listEntries()) {
            if (Files.deleteIfExists(entry)) {
                removed++;
            }
        }
        return removed;
    }

    /**
     * Evict least-recently-used entries until the cache fits its budget.
     * Returns how many entries were evicted.
     */
    public synchronized int enforceLimit() throws IOException {
        return enforceLimitLocked(null);
    }

    private int enforceLimitLocked(Path keep) throws IOException {
        List<Path> entries = listEntries();
        long total = 0;
        for (Path entry : entries) {
            total += sizeQuietly(entry);
        }
        if (total <= config.maxBytes()) {
            return 0;
        }
        entries.sort(Comparator.comparingLong(ChronicDisk::lastModifiedQuietly));
        int evicted = 0;
        for (Path entry : entries) {
            if (total <= config.maxBytes()) {
                break;
            }
            if (keep != null && entry.equals(keep)) {
                continue;
            }
            long size = sizeQuietly(entry);
            if (Files.deleteIfExists(entry)) {
                total -= size;
                evicted++;
                evictions++;
                bytesEvicted += size;
            }
        }
        return evicted;
    }

    public synchronized DiskStats stats() {
        long currentBytes = 0;
        int entryCount = 0;
        try {
            for (Path entry : listEntries()) {
                currentBytes += sizeQuietly(entry);
                entryCount++;
            }
        } catch (IOException ignored) {
            // stats are best-effort accounting
        }
        return new DiskStats(hits, misses, corruptMisses, puts,
                evictions, bytesEvicted, entryCount, currentBytes, config.maxBytes());
    }

    private List<Path> listEntries() throws IOException {
        List<Path> entries = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return entries;
        }
        try (Stream<Path> walk = Files.walk(root, 2)) {
            walk.filter(p -> Files.isRegularFile(p)
                            && p.getFileName().toString().endsWith(ENTRY_SUFFIX))
                    .forEach(entries::add);
        }
        return entries;
    }

    private void deleteOrphanTemps() {
        try (Stream<Path> walk = Files.walk(root, 2)) {
            walk.filter(p -> Files.isRegularFile(p)
                            && p.getFileName().toString().contains(".tmp-"))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                            // orphan temp; limit cleanup will not count it
                        }
                    });
        } catch (IOException ignored) {
            // fresh root
        }
    }

    private static long sizeQuietly(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0;
        }
    }

    private static long lastModifiedQuietly(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    /** Accounting snapshot, feeding ChronicBrain/ChronicCache style budgets. */
    public record DiskStats(long hits, long misses, long corruptMisses, long puts,
                            long evictions, long bytesEvicted, int entryCount,
                            long currentBytes, long maxBytes) {
    }
}
