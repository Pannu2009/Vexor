package com.arzh.vexor.client.render.vault;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Running account of what the vault actually holds.
 *
 * <p>Every figure is fed from real allocations: payload byte sizes are sums
 * of array lengths (see {@link MeshPayload#byteSize()}), counts change only
 * on put/replace/evict. There are no estimated per-section constants.
 * Counters are atomic so the perf overlay can read them lock-free while bake
 * workers write.
 */
public final class MemoryLedger {

    private final AtomicLong payloadBytes = new AtomicLong();
    private final AtomicLong payloadCount = new AtomicLong();
    private final AtomicLong bucketCount = new AtomicLong();
    private final AtomicLong evictedBuckets = new AtomicLong();
    private final AtomicLong evictedPayloads = new AtomicLong();

    /** Point-in-time view of the ledger. */
    public record Snapshot(long payloadBytes, long payloadCount, long bucketCount,
                           long evictedBuckets, long evictedPayloads) {
    }

    void payloadAdded(long bytes) {
        payloadBytes.addAndGet(bytes);
        payloadCount.incrementAndGet();
    }

    void payloadRemoved(long bytes) {
        payloadBytes.addAndGet(-bytes);
        payloadCount.decrementAndGet();
    }

    /** Replace: byte delta applied, count unchanged. */
    void payloadReplaced(long oldBytes, long newBytes) {
        payloadBytes.addAndGet(newBytes - oldBytes);
    }

    void bucketCreated() {
        bucketCount.incrementAndGet();
    }

    void bucketEvicted(long payloadsInBucket) {
        bucketCount.decrementAndGet();
        evictedBuckets.incrementAndGet();
        evictedPayloads.addAndGet(payloadsInBucket);
    }

    public long payloadBytes() {
        return payloadBytes.get();
    }

    public long payloadCount() {
        return payloadCount.get();
    }

    public long bucketCount() {
        return bucketCount.get();
    }

    public Snapshot snapshot() {
        return new Snapshot(payloadBytes.get(), payloadCount.get(), bucketCount.get(),
                evictedBuckets.get(), evictedPayloads.get());
    }
}
