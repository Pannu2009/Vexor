package com.arzh.vexor.client.render.vault;

import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Bounded store of baked section mesh payloads, keyed by section address.
 *
 * <p>Sections live in 4×4×4 {@link VaultBucket}s. A byte budget bounds total
 * held payload bytes (measured from real array lengths via
 * {@link MemoryLedger}); after each {@link #put}, least-recently-touched
 * whole buckets are evicted until the vault is back under budget. Evicted
 * sections are not an error — they re-bake on demand (fail-open).
 *
 * <p>Threading: one read/write lock. Bake workers {@code put}/{@code evict}
 * under the write lock; the render thread {@code get}s under the read lock,
 * concurrently with other readers. LRU ticks are atomic per bucket so reads
 * never need the write lock just to record use. Payloads are immutable, so a
 * returned reference remains valid after the lock is released. Render code
 * that uploads/draws from a bucket should {@link #pin} it for the duration
 * so eviction cannot pull it mid-draw.
 *
 * <p>Core contract used: {@code SectionAddress} exposes section coordinates
 * as {@code int sx()}, {@code int sy()}, {@code int sz()}.
 */
public final class SectionVault {

    private final long byteBudget;
    private final MemoryLedger ledger = new MemoryLedger();
    private final Map<Long, VaultBucket> buckets = new HashMap<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final AtomicLong tickSource = new AtomicLong();

    /**
     * @param byteBudget maximum payload bytes to retain; eviction runs after
     *                   puts that exceed it. Must be positive. A single
     *                   payload larger than the budget is still stored (its
     *                   bucket is exempt from that eviction pass).
     */
    public SectionVault(long byteBudget) {
        if (byteBudget <= 0) {
            throw new IllegalArgumentException("byteBudget must be > 0: " + byteBudget);
        }
        this.byteBudget = byteBudget;
    }

    public long byteBudget() {
        return byteBudget;
    }

    public MemoryLedger ledger() {
        return ledger;
    }

    /**
     * Stores (or replaces) the payload for a section, then evicts
     * least-recently-touched unpinned buckets until under budget.
     *
     * @return handle to the stored slot, for later staleness checks
     */
    public SlotHandle put(SectionAddress address, StoredMesh payload) {
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(payload, "payload");
        long key = keyFor(address);
        int slot = VaultBucket.slotIndex(address.sx(), address.sy(), address.sz());
        lock.writeLock().lock();
        try {
            VaultBucket bucket = buckets.get(key);
            if (bucket == null) {
                bucket = new VaultBucket(key);
                buckets.put(key, bucket);
                ledger.bucketCreated();
            }
            StoredMesh previous = bucket.store(slot, payload);
            if (previous == null) {
                ledger.payloadAdded(payload.byteSize());
            } else {
                ledger.payloadReplaced(previous.byteSize(), payload.byteSize());
            }
            bucket.touch(tickSource.incrementAndGet());
            SlotHandle handle = new SlotHandle(key, slot, bucket.generation(slot));
            evictOverBudget(key);
            return handle;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Payload for a section, if present. Records an LRU touch on hit. */
    public Optional<StoredMesh> get(SectionAddress address) {
        Objects.requireNonNull(address, "address");
        long key = keyFor(address);
        int slot = VaultBucket.slotIndex(address.sx(), address.sy(), address.sz());
        lock.readLock().lock();
        try {
            VaultBucket bucket = buckets.get(key);
            if (bucket == null) {
                return Optional.empty();
            }
            StoredMesh payload = bucket.slot(slot);
            if (payload == null) {
                return Optional.empty();
            }
            bucket.touch(tickSource.incrementAndGet());
            return Optional.of(payload);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Removes one section's payload. Returns true if one was present. */
    public boolean evict(SectionAddress address) {
        Objects.requireNonNull(address, "address");
        long key = keyFor(address);
        int slot = VaultBucket.slotIndex(address.sx(), address.sy(), address.sz());
        lock.writeLock().lock();
        try {
            VaultBucket bucket = buckets.get(key);
            if (bucket == null) {
                return false;
            }
            StoredMesh previous = bucket.store(slot, null);
            if (previous == null) {
                return false;
            }
            ledger.payloadRemoved(previous.byteSize());
            if (bucket.occupied() == 0 && !bucket.isPinned()) {
                buckets.remove(key);
                ledger.bucketEvicted(0);
            }
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Drops everything (world change / settings reset). Pins are ignored:
     *  callers must not hold payloads across a clear. */
    public void clear() {
        lock.writeLock().lock();
        try {
            // Counted as evictions in the ledger: from the ledger's point of
            // view the data left the vault either way.
            for (VaultBucket bucket : buckets.values().toArray(new VaultBucket[0])) {
                removeBucket(bucket);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** True if the handle still points at the payload it was issued for. */
    public boolean isCurrent(SlotHandle handle) {
        Objects.requireNonNull(handle, "handle");
        lock.readLock().lock();
        try {
            VaultBucket bucket = buckets.get(handle.bucketKey());
            return bucket != null
                    && bucket.slot(handle.slotIndex()) != null
                    && bucket.generation(handle.slotIndex()) == handle.generation();
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Pins the bucket containing a section against eviction. Pin/unpin must
     * balance; pinning a section with no bucket yet is a no-op returning
     * false (nothing to protect).
     */
    public boolean pin(SectionAddress address) {
        Objects.requireNonNull(address, "address");
        long key = keyFor(address);
        lock.readLock().lock();
        try {
            VaultBucket bucket = buckets.get(key);
            if (bucket == null) {
                return false;
            }
            bucket.pin();
            return true;
        } finally {
            lock.readLock().unlock();
        }
    }

    public void unpin(SectionAddress address) {
        Objects.requireNonNull(address, "address");
        long key = keyFor(address);
        lock.readLock().lock();
        try {
            VaultBucket bucket = buckets.get(key);
            if (bucket != null) {
                bucket.unpin();
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    private static long keyFor(SectionAddress address) {
        return VaultBucket.packKey(
                VaultBucket.bucketCoord(address.sx()),
                VaultBucket.bucketCoord(address.sy()),
                VaultBucket.bucketCoord(address.sz()));
    }

    /**
     * Evicts least-recently-touched unpinned buckets (never {@code exemptKey},
     * the bucket just written) until ledger bytes fit the budget or nothing
     * evictable remains. Caller holds the write lock. Scan is O(buckets) per
     * eviction; bucket count is bounded by budget / typical payload size.
     */
    private void evictOverBudget(long exemptKey) {
        while (ledger.payloadBytes() > byteBudget) {
            VaultBucket victim = null;
            for (VaultBucket bucket : buckets.values()) {
                if (bucket.bucketKey() == exemptKey || bucket.isPinned()) {
                    continue;
                }
                if (victim == null || bucket.lastTouchTick() < victim.lastTouchTick()) {
                    victim = bucket;
                }
            }
            if (victim == null) {
                return; // everything pinned or exempt: stay over budget, fail-open
            }
            removeBucket(victim);
        }
    }

    private void removeBucket(VaultBucket bucket) {
        buckets.remove(bucket.bucketKey());
        for (int i = 0; i < VaultBucket.SLOT_COUNT; i++) {
            StoredMesh payload = bucket.slot(i);
            if (payload != null) {
                ledger.payloadRemoved(payload.byteSize());
            }
        }
        ledger.bucketEvicted(bucket.occupied());
    }

    /** Number of buckets currently held. */
    public int bucketCount() {
        lock.readLock().lock();
        try {
            return buckets.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    // Package-private for tests: iterate bucket keys without exposing the map.
    Iterator<Long> bucketKeysForTest() {
        lock.readLock().lock();
        try {
            return buckets.keySet().stream().toList().iterator();
        } finally {
            lock.readLock().unlock();
        }
    }
}
