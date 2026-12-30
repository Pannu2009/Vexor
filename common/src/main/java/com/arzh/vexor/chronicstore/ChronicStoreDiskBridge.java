package com.arzh.vexor.chronicstore;

import com.arzh.vexor.chronicdisk.CacheKey;
import com.arzh.vexor.chronicdisk.ChronicDisk;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Reuse bridge between ChronicStore (in-memory lifecycle/dedup) and
 * ChronicDisk (SSD derived-data cache): derived bytes are computed once,
 * persisted under a fingerprint of their inputs, and on later runs/reloads
 * loaded from disk and interned into the store instead of recomputed.
 * A corrupted or stale disk entry is just a miss — recompute and rewrite.
 * Derived data only; the disk layer refuses world-save material.
 */
public final class ChronicStoreDiskBridge {

    private final ChronicStore store;
    private final ChronicDisk disk;

    public ChronicStoreDiskBridge(ChronicStore store, ChronicDisk disk) {
        this.store = Objects.requireNonNull(store, "store");
        this.disk = Objects.requireNonNull(disk, "disk");
    }

    public record DerivedResult(ChronicStore.ReloadResult registration, boolean fromDisk) {
    }

    /**
     * Register a named derived resource, reusing the disk copy when the
     * input fingerprint matches. {@code compute} runs only on a disk miss.
     * The returned handle is borrowed from the store registry.
     */
    public DerivedResult registerDerived(String name, ResourceKind kind, CacheKey key,
                                         Supplier<byte[]> compute) throws IOException {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(compute, "compute");
        Optional<byte[]> cached = disk.get(key);
        if (cached.isPresent()) {
            return new DerivedResult(store.register(name, kind, cached.get()), true);
        }
        byte[] computed = Objects.requireNonNull(compute.get(), "compute returned null");
        disk.put(key, computed);
        return new DerivedResult(store.register(name, kind, computed), false);
    }

    /** Persist a live blob's bytes as derived data under the given key. */
    public void persist(BlobHandle handle, CacheKey key) throws IOException {
        disk.put(key, store.copyBytes(handle));
    }

    /** Load derived bytes from disk and intern them; caller owns the reference. */
    public Optional<BlobHandle> loadInterned(ResourceKind kind, CacheKey key) {
        return disk.get(key).map(bytes -> store.intern(kind, bytes));
    }
}
