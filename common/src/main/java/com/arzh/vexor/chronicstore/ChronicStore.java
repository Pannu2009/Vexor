package com.arzh.vexor.chronicstore;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * ChronicStore — lifecycle, deduplication and reuse registry for immutable
 * resources (textures, models, buffers, derived data blobs).
 *
 * <ul>
 *   <li>Dedup: identical bytes of the same kind intern to one shared blob;
 *       later interns are accounted as bytes saved.</li>
 *   <li>Reference counting with generation counters: a handle from a dead
 *       incarnation is rejected as stale, never aliased to new data.</li>
 *   <li>Deferred deletion: when the last reference drops, the deleter
 *       callback is queued and only runs when the owner thread drains the
 *       queue (the GL/render thread in game), never on an arbitrary
 *       releasing thread.</li>
 *   <li>Reload diff: named resources are kept when unchanged, replaced
 *       when changed, released when removed — unchanged work is reused
 *       across reloads instead of rebuilt.</li>
 *   <li>Byte accounting per kind, plus a leak report at shutdown.</li>
 * </ul>
 *
 * Blobs are immutable: bytes are copied in and out. Pure Java, no
 * dependencies. All methods are thread-safe; deleter callbacks run outside
 * the store lock on the draining (owner) thread.
 */
public final class ChronicStore {

    /** Runs on the owner thread when a blob's last reference is gone. */
    @FunctionalInterface
    public interface Deleter {
        void onDelete(BlobHandle handle);
    }

    /** Thrown when a handle's blob incarnation no longer exists. */
    public static final class StaleHandleException extends IllegalStateException {
        public StaleHandleException(BlobHandle handle) {
            super("stale handle: " + handle.blobId() + " gen " + handle.generation());
        }
    }

    public enum ReloadOutcome {ADDED, KEPT, REPLACED}

    public record ReloadResult(ReloadOutcome outcome, BlobHandle handle) {
    }

    public record LeakEntry(String name, BlobHandle handle, int refCount) {
    }

    public record LeakReport(List<LeakEntry> namedStillHeld, int liveBlobs, long liveBytes) {
        public boolean isClean() {
            return namedStillHeld.isEmpty() && liveBlobs == 0;
        }
    }

    public record Snapshot(int liveBlobs, long liveBytes, int namedResources,
                           long dedupHits, long dedupBytesSaved,
                           int pendingDeletions, Map<ResourceKind, Long> bytesByKind) {
    }

    private static final class Blob {
        final BlobHandle handle;
        final byte[] bytes;
        int refCount;

        Blob(BlobHandle handle, byte[] bytes) {
            this.handle = handle;
            this.bytes = bytes;
            this.refCount = 1;
        }
    }

    private final Deleter deleter;
    private final Map<String, Blob> blobsById = new HashMap<>();
    private final Map<String, BlobHandle> named = new HashMap<>();
    private final ArrayDeque<BlobHandle> deletionQueue = new ArrayDeque<>();
    private long nextGeneration = 1;
    private long dedupHits;
    private long dedupBytesSaved;
    private Thread ownerThread;
    private volatile boolean drainRequested;
    private boolean closed;

    public ChronicStore() {
        this(handle -> {
        });
    }

    public ChronicStore(Deleter deleter) {
        this.deleter = Objects.requireNonNull(deleter, "deleter");
        this.ownerThread = Thread.currentThread();
    }

    // ---- dedup / lifecycle ------------------------------------------------

    /**
     * Intern immutable bytes. Identical content of the same kind returns
     * the existing shared blob. The caller owns one reference and must
     * {@link #release(BlobHandle)} it.
     */
    public synchronized BlobHandle intern(ResourceKind kind, byte[] bytes) {
        checkOpen();
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(bytes, "bytes");
        String blobId = contentId(kind, bytes);
        Blob existing = blobsById.get(blobId);
        if (existing != null) {
            existing.refCount++;
            dedupHits++;
            dedupBytesSaved += bytes.length;
            return existing.handle;
        }
        BlobHandle handle = new BlobHandle(blobId, nextGeneration++, kind, bytes.length);
        blobsById.put(blobId, new Blob(handle, bytes.clone()));
        return handle;
    }

    /** Take another reference on a live handle. Stale handles are rejected. */
    public synchronized BlobHandle acquire(BlobHandle handle) {
        checkOpen();
        Blob blob = liveBlob(handle);
        blob.refCount++;
        return blob.handle;
    }

    /**
     * Drop one reference. At zero the blob leaves the registry and its
     * deletion is queued for the owner thread; it is not deleted here.
     */
    public synchronized void release(BlobHandle handle) {
        Blob blob = liveBlob(handle);
        if (--blob.refCount == 0) {
            blobsById.remove(handle.blobId());
            deletionQueue.addLast(blob.handle);
        }
    }

    public synchronized boolean isLive(BlobHandle handle) {
        Blob blob = blobsById.get(handle.blobId());
        return blob != null && blob.handle.generation() == handle.generation();
    }

    public synchronized int refCount(BlobHandle handle) {
        return liveBlob(handle).refCount;
    }

    /** Defensive copy of the blob's bytes. */
    public synchronized byte[] copyBytes(BlobHandle handle) {
        return liveBlob(handle).bytes.clone();
    }

    private Blob liveBlob(BlobHandle handle) {
        Objects.requireNonNull(handle, "handle");
        Blob blob = blobsById.get(handle.blobId());
        if (blob == null || blob.handle.generation() != handle.generation()) {
            throw new StaleHandleException(handle);
        }
        return blob;
    }

    // ---- named registry / reload diff -------------------------------------

    /**
     * Register (or re-register on reload) a named resource. Unchanged
     * content is KEPT — the same blob, no rebuild, no refcount churn.
     * Changed content REPLACES it and releases the old named reference.
     * The returned handle is borrowed from the registry: do not release
     * it; {@link #acquire(BlobHandle)} first if you need your own reference.
     */
    public synchronized ReloadResult register(String name, ResourceKind kind, byte[] bytes) {
        checkOpen();
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(bytes, "bytes");
        BlobHandle current = named.get(name);
        String blobId = contentId(kind, bytes);
        if (current != null && current.blobId().equals(blobId) && isLive(current)) {
            return new ReloadResult(ReloadOutcome.KEPT, current);
        }
        BlobHandle fresh = intern(kind, bytes); // registry's reference
        named.put(name, fresh);
        if (current != null) {
            release(current);
            return new ReloadResult(ReloadOutcome.REPLACED, fresh);
        }
        return new ReloadResult(ReloadOutcome.ADDED, fresh);
    }

    /** Remove a named resource, releasing the registry's reference. */
    public synchronized boolean unregister(String name) {
        BlobHandle current = named.remove(name);
        if (current == null) {
            return false;
        }
        if (isLive(current)) {
            release(current);
        }
        return true;
    }

    public synchronized Optional<BlobHandle> lookup(String name) {
        BlobHandle handle = named.get(name);
        return handle != null && isLive(handle) ? Optional.of(handle) : Optional.empty();
    }

    /**
     * Reload diff against a fresh name set: names absent from
     * {@code presentNames} are removed (released); the rest are left for
     * {@link #register} to keep or replace. Returns removed names.
     */
    public synchronized List<String> pruneAbsent(java.util.Set<String> presentNames) {
        Objects.requireNonNull(presentNames, "presentNames");
        List<String> removed = new ArrayList<>();
        for (String name : new ArrayList<>(named.keySet())) {
            if (!presentNames.contains(name)) {
                unregister(name);
                removed.add(name);
            }
        }
        return removed;
    }

    // ---- deferred deletion (owner thread) ----------------------------------

    /** Make the calling thread the owner allowed to drain deletions. */
    public synchronized void bindOwnerThread() {
        ownerThread = Thread.currentThread();
    }

    public synchronized boolean isOwnerThread() {
        return Thread.currentThread() == ownerThread;
    }

    /**
     * Ask the owner thread to drain deletions (ChronicBrain RAM
     * lane). Safe from any thread; the deleter callbacks themselves
     * still run only on the owner thread via {@link #drainDeletions}.
     * Live/named blobs are never dropped by a trim request.
     */
    public void requestDeletionDrain() {
        drainRequested = true;
    }

    public boolean deletionDrainRequested() {
        return drainRequested;
    }

    /**
     * Run queued deleter callbacks, at most {@code max} of them. Owner
     * thread only — this is what keeps GPU/resource deletion on the thread
     * that owns the context. Returns how many ran.
     */
    public int drainDeletions(int max) {
        List<BlobHandle> batch = new ArrayList<>();
        synchronized (this) {
            if (Thread.currentThread() != ownerThread) {
                throw new IllegalStateException(
                        "deletions must drain on the owner thread (" + ownerThread.getName()
                                + "), not " + Thread.currentThread().getName());
            }
            drainRequested = false;
            while (!deletionQueue.isEmpty() && batch.size() < max) {
                batch.add(deletionQueue.pollFirst());
            }
        }
        for (BlobHandle handle : batch) {
            deleter.onDelete(handle);
        }
        return batch.size();
    }

    public synchronized int pendingDeletions() {
        return deletionQueue.size();
    }

    // ---- accounting / shutdown ----------------------------------------------

    public synchronized Snapshot snapshot() {
        Map<ResourceKind, Long> byKind = new EnumMap<>(ResourceKind.class);
        long liveBytes = 0;
        for (Blob blob : blobsById.values()) {
            liveBytes += blob.bytes.length;
            byKind.merge(blob.handle.kind(), (long) blob.bytes.length, Long::sum);
        }
        return new Snapshot(blobsById.size(), liveBytes, named.size(),
                dedupHits, dedupBytesSaved, deletionQueue.size(), Map.copyOf(byKind));
    }

    /** What is still held right now — the shutdown leak report. */
    public synchronized LeakReport leakReport() {
        List<LeakEntry> held = new ArrayList<>();
        for (Map.Entry<String, BlobHandle> entry : named.entrySet()) {
            Blob blob = blobsById.get(entry.getValue().blobId());
            if (blob != null) {
                held.add(new LeakEntry(entry.getKey(), blob.handle, blob.refCount));
            }
        }
        long liveBytes = blobsById.values().stream().mapToLong(b -> b.bytes.length).sum();
        return new LeakReport(List.copyOf(held), blobsById.size(), liveBytes);
    }

    /**
     * Close the store and report leaks. Existing references can still be
     * released and deletions drained; new interns/registers are refused.
     */
    public synchronized LeakReport close() {
        closed = true;
        return leakReport();
    }

    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("ChronicStore is closed");
        }
    }

    static String contentId(ResourceKind kind, byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(kind.name().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(bytes);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
