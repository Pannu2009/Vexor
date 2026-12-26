package com.arzh.vexor.feature.memory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure bounded cache with least-recently-used eviction, built so a cache
 * can never be the thing that leaks: it is instance-scoped (no static
 * state), capped by entry count and optionally by estimated retained
 * bytes, and tied to a lifecycle {@linkplain #advanceGeneration()
 * generation} so work computed for an unloaded world cannot repopulate
 * it after the owner has moved on.
 *
 * <p>Eviction is strict LRU: {@link #get} and {@link #put} mark an entry
 * most-recently-used, and whenever a put leaves the cache over either
 * cap, eldest entries are evicted until it is back inside both. A single
 * entry heavier than the byte cap is refused outright rather than
 * flushing everything else to make room for it. {@code maxEntries == 0}
 * is a disabled cache: puts store nothing and gets always miss, which is
 * the fail-open shape a switched-off feature wants.
 *
 * <p>All methods are synchronized, so one instance may be shared across
 * threads (for example a worker computing values and the main thread
 * reading them, with {@link #putInGeneration} rejecting results that
 * arrive after a world unload). Removal notifications are delivered
 * after the mutation, outside the lock, so a listener may safely release
 * resources; it must still return promptly and must not block.
 *
 * <p>No Minecraft classes: adapters own lifecycle events and call
 * {@link #advanceGeneration()}, {@link #clear()} or {@link #close()} on
 * disconnect / dimension change / feature shutdown.
 */
public final class LeakGuardLogic<K, V> implements AutoCloseable {
    /** Default entry bound for the no-arg constructor. */
    public static final int DEFAULT_MAX_ENTRIES = 8192;

    /** Estimates the retained bytes of one entry. Implementations should
     *  count key, value and per-entry overhead; the estimate is only as
     *  honest as this function. Called under the cache lock on every
     *  {@code put}, so it must be fast, must return {@code >= 0}, and
     *  must not call back into the same cache. */
    @FunctionalInterface
    public interface Weigher<K, V> {
        long weigh(K key, V value);
    }

    /** Notified once per entry that leaves the cache, after the cache
     *  has already been mutated and outside its lock. A listener that
     *  throws does not break the cache: the failure is counted in
     *  {@link Stats#listenerFailures} and remaining notifications still
     *  run. Typical use: close or release the evicted value. */
    @FunctionalInterface
    public interface RemovalListener<K, V> {
        void onRemoval(K key, V value, RemovalReason reason);
    }

    /** Why an entry left the cache. */
    public enum RemovalReason {
        /** Evicted because the entry-count cap was exceeded. */
        CAPACITY_ENTRIES,
        /** Evicted because the retained-bytes cap was exceeded. */
        CAPACITY_BYTES,
        /** Evicted by an explicit {@code trimToSize}/{@code trimToBytes}. */
        TRIM,
        /** Replaced by a newer value under the same key. */
        REPLACED,
        /** Explicitly removed, or dropped because its replacement was
         *  refused as oversized (the stale value must not keep serving). */
        REMOVED,
        /** Dropped by {@link #clear()}. */
        CLEARED,
        /** Dropped by {@link #advanceGeneration()} (lifecycle moved on). */
        GENERATION,
        /** Dropped by {@link #close()}. */
        CLOSED
    }

    /** Point-in-time counters. {@code evictions} counts capacity and
     *  trim evictions only; clear/generation/close drops are lifecycle,
     *  not eviction. Counters survive {@link #clear()} and describe the
     *  cache's lifetime until {@link #resetStats()}. */
    public record Stats(long hits, long misses, long evictions,
                        long rejectedOversized, long rejectedStaleGeneration,
                        long listenerFailures, int size, int maxEntries,
                        long estimatedRetainedBytes, long maxRetainedBytes,
                        long generation, boolean closed) {}

    private record Entry<V>(V value, long weight) {}
    private record Removed<K, V>(K key, V value, RemovalReason reason) {}

    /** Lazily-filled removal list; only allocated when a listener exists,
     *  so listener-free puts allocate nothing beyond the map entry. */
    private static final class RemovalBatch<K, V> {
        private List<Removed<K, V>> entries;
        void add(K key, V value, RemovalReason reason) {
            if (entries == null) entries = new ArrayList<>();
            entries.add(new Removed<>(key, value, reason));
        }
    }

    private final int maxEntries;
    private final long maxRetainedBytes;
    private final Weigher<? super K, ? super V> weigher;
    private final RemovalListener<? super K, ? super V> listener;
    // Access-order map: get/put refresh recency, iteration starts at the
    // least-recently-used entry. containsKey does not refresh recency.
    private final LinkedHashMap<K, Entry<V>> cache;

    private long retainedBytes;
    private long generation;
    private boolean closed;
    private long hits;
    private long misses;
    private long evictions;
    private long rejectedOversized;
    private long rejectedStaleGeneration;
    private long listenerFailures;

    /** Entry-bounded cache with {@link #DEFAULT_MAX_ENTRIES}; byte
     *  accounting is off, so {@link #estimatedRetainedBytes()} is 0. */
    public LeakGuardLogic() {
        this(DEFAULT_MAX_ENTRIES);
    }

    /** Entry-bounded cache; byte accounting off (retained estimate 0).
     *  @param maxEntries entry cap; 0 disables storing, must be &gt;= 0 */
    public LeakGuardLogic(int maxEntries) {
        this(maxEntries, Long.MAX_VALUE, (key, value) -> 0L, null);
    }

    /** Entry- and byte-bounded cache.
     *  @param maxEntries entry cap; 0 disables storing, must be &gt;= 0
     *  @param maxRetainedBytes estimated-byte cap, must be &gt;= 0
     *  @param weigher per-entry byte estimate, must not be null */
    public LeakGuardLogic(int maxEntries, long maxRetainedBytes,
                          Weigher<? super K, ? super V> weigher) {
        this(maxEntries, maxRetainedBytes, weigher, null);
    }

    /** As above, plus a removal listener (may be null). */
    public LeakGuardLogic(int maxEntries, long maxRetainedBytes,
                          Weigher<? super K, ? super V> weigher,
                          RemovalListener<? super K, ? super V> listener) {
        if (maxEntries < 0) {
            throw new IllegalArgumentException("maxEntries must be >= 0: " + maxEntries);
        }
        if (maxRetainedBytes < 0) {
            throw new IllegalArgumentException("maxRetainedBytes must be >= 0: " + maxRetainedBytes);
        }
        this.maxEntries = maxEntries;
        this.maxRetainedBytes = maxRetainedBytes;
        this.weigher = Objects.requireNonNull(weigher, "weigher");
        this.listener = listener;
        // Do not pre-size to a huge requested cap; let the map grow.
        this.cache = new LinkedHashMap<>(Math.min(Math.max(maxEntries, 1), 1024), 0.75f, true);
    }

    /** Pure planning helper: entries that must leave a cache of
     *  {@code size} to satisfy {@code maxEntries}. Negative inputs are
     *  clamped to 0, so a bad config value plans a full drain, not a
     *  negative eviction. */
    public static int evictionsNeeded(int size, int maxEntries) {
        return Math.max(0, Math.max(0, size) - Math.max(0, maxEntries));
    }

    /** Pure planning helper: whether adding {@code addedBytes} to
     *  {@code currentBytes} stays within {@code maxBytes}. Overflow-safe;
     *  any negative input does not fit. */
    public static boolean fitsWithin(long currentBytes, long addedBytes, long maxBytes) {
        return currentBytes >= 0 && addedBytes >= 0 && maxBytes >= 0
                && currentBytes <= maxBytes && addedBytes <= maxBytes - currentBytes;
    }

    /**
     * Returns the value for {@code key}, marking it most-recently-used,
     * or {@code null} on a miss (including a null key, a disabled cache,
     * and after {@link #close()}). Null values are never stored, so null
     * unambiguously means "not resident; recompute it".
     */
    public synchronized V get(K key) {
        if (key == null) return null;
        Entry<V> entry = cache.get(key);
        if (entry == null) {
            misses++;
            return null;
        }
        hits++;
        return entry.value();
    }

    /** Like {@link #get} but without refreshing recency or counters.
     *  O(size); for diagnostics and tests, not hot paths. */
    public synchronized V peek(K key) {
        if (key == null) return null;
        for (Map.Entry<K, Entry<V>> e : cache.entrySet()) {
            if (key.equals(e.getKey())) return e.getValue().value();
        }
        return null;
    }

    /** Whether {@code key} is resident. Does not affect recency or counters. */
    public synchronized boolean containsKey(K key) {
        return key != null && cache.containsKey(key);
    }

    /**
     * Stores {@code value} under {@code key} as most-recently-used, then
     * evicts eldest entries until both caps hold again.
     *
     * @return true if stored; false if the cache is disabled or closed,
     *         or the entry alone exceeds the byte cap (in which case any
     *         previous value under the key is dropped, never left stale)
     * @throws NullPointerException if key or value is null
     * @throws IllegalArgumentException if the weigher returns a negative
     *         weight; the cache is left unmutated
     */
    public boolean put(K key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        RemovalBatch<K, V> batch = newBatch();
        boolean stored;
        synchronized (this) {
            stored = !closed && putLocked(key, value, batch);
        }
        notifyRemoved(batch);
        return stored;
    }

    /**
     * {@link #put} guarded by lifecycle generation: if
     * {@code expectedGeneration} is not the current
     * {@link #generation()}, the value was computed for a world/session
     * that has already been torn down, so it is refused instead of
     * re-retaining that world's data after the clear.
     *
     * @return true if stored; false if stale, disabled, closed, or oversized
     */
    public boolean putInGeneration(long expectedGeneration, K key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        RemovalBatch<K, V> batch = newBatch();
        boolean stored;
        synchronized (this) {
            if (closed) {
                stored = false;
            } else if (expectedGeneration != generation) {
                rejectedStaleGeneration++;
                stored = false;
            } else {
                stored = putLocked(key, value, batch);
            }
        }
        notifyRemoved(batch);
        return stored;
    }

    /** Removes {@code key}; returns the previous value or null.
     *  Not counted as an eviction. */
    public V remove(K key) {
        if (key == null) return null;
        RemovalBatch<K, V> batch = newBatch();
        V previous;
        synchronized (this) {
            Entry<V> old = cache.remove(key);
            if (old == null) {
                previous = null;
            } else {
                afterRemovalLocked(old.weight());
                addToBatch(batch, key, old.value(), RemovalReason.REMOVED);
                previous = old.value();
            }
        }
        notifyRemoved(batch);
        return previous;
    }

    /** Drops all entries (reason {@link RemovalReason#CLEARED}).
     *  Counters and generation are retained. */
    public void clear() {
        RemovalBatch<K, V> batch = newBatch();
        synchronized (this) {
            drainLocked(RemovalReason.CLEARED, batch);
        }
        notifyRemoved(batch);
    }

    /**
     * Ends the current lifecycle generation: drops all entries (reason
     * {@link RemovalReason#GENERATION}) and advances the generation, so
     * in-flight {@link #putInGeneration} calls stamped with the old
     * generation are refused. Call on world unload / disconnect.
     *
     * @return the new generation; on a closed cache, the unchanged one
     */
    public long advanceGeneration() {
        RemovalBatch<K, V> batch = newBatch();
        long current;
        synchronized (this) {
            if (!closed) {
                drainLocked(RemovalReason.GENERATION, batch);
                generation++;
            }
            current = generation;
        }
        notifyRemoved(batch);
        return current;
    }

    /** Forced eviction under memory pressure: evicts eldest entries
     *  until at most {@code targetSize} remain (negative clamps to 0).
     *  @return how many entries were evicted */
    public int trimToSize(int targetSize) {
        RemovalBatch<K, V> batch = newBatch();
        int evicted;
        synchronized (this) {
            evicted = evictDownToLocked(Math.max(0, targetSize), Long.MAX_VALUE, false, batch);
        }
        notifyRemoved(batch);
        return evicted;
    }

    /** Forced eviction under memory pressure: evicts eldest entries
     *  until the retained estimate is at most {@code targetBytes}
     *  (negative clamps to 0). No-op when byte accounting is off.
     *  @return how many entries were evicted */
    public int trimToBytes(long targetBytes) {
        RemovalBatch<K, V> batch = newBatch();
        int evicted;
        synchronized (this) {
            evicted = evictDownToLocked(Integer.MAX_VALUE, Math.max(0L, targetBytes), false, batch);
        }
        notifyRemoved(batch);
        return evicted;
    }

    /**
     * Terminal shutdown: drops all entries (reason
     * {@link RemovalReason#CLOSED}); later puts store nothing and gets
     * miss. Idempotent. Counters remain readable for diagnostics.
     */
    @Override
    public void close() {
        RemovalBatch<K, V> batch = newBatch();
        synchronized (this) {
            if (!closed) {
                closed = true;
                drainLocked(RemovalReason.CLOSED, batch);
            }
        }
        notifyRemoved(batch);
    }

    public synchronized int size() { return cache.size(); }
    public synchronized boolean isEmpty() { return cache.isEmpty(); }
    public int maxEntries() { return maxEntries; }
    public long maxRetainedBytes() { return maxRetainedBytes; }
    /** Sum of weigher estimates for resident entries; 0 when byte
     *  accounting is off. Saturates at {@link Long#MAX_VALUE}. */
    public synchronized long estimatedRetainedBytes() { return retainedBytes; }
    public synchronized long hits() { return hits; }
    public synchronized long misses() { return misses; }
    public synchronized long evictions() { return evictions; }
    public synchronized long generation() { return generation; }
    public synchronized boolean isClosed() { return closed; }

    /** Resident keys, eldest (next eviction victim) first. A snapshot;
     *  taking it does not affect recency. */
    public synchronized List<K> keysSnapshot() {
        return List.copyOf(new ArrayList<>(cache.keySet()));
    }

    public synchronized Stats stats() {
        return new Stats(hits, misses, evictions, rejectedOversized,
                rejectedStaleGeneration, listenerFailures, cache.size(),
                maxEntries, retainedBytes, maxRetainedBytes, generation, closed);
    }

    /** Zeroes the lifetime counters; contents and generation are kept. */
    public synchronized void resetStats() {
        hits = 0;
        misses = 0;
        evictions = 0;
        rejectedOversized = 0;
        rejectedStaleGeneration = 0;
        listenerFailures = 0;
    }

    // ---- internals; every *Locked method requires holding this lock ----

    private boolean putLocked(K key, V value, RemovalBatch<K, V> batch) {
        if (maxEntries == 0) return false;
        // Weigh before mutating: a throwing/negative weigher leaves the
        // cache exactly as it was, previous value included.
        long weight = weigher.weigh(key, value);
        if (weight < 0) {
            throw new IllegalArgumentException("weigher returned negative weight: " + weight);
        }
        if (weight > maxRetainedBytes) {
            rejectedOversized++;
            Entry<V> old = cache.remove(key);
            if (old != null) {
                afterRemovalLocked(old.weight());
                addToBatch(batch, key, old.value(), RemovalReason.REMOVED);
            }
            return false;
        }
        Entry<V> old = cache.remove(key);
        if (old != null) {
            afterRemovalLocked(old.weight());
            addToBatch(batch, key, old.value(), RemovalReason.REPLACED);
        }
        cache.put(key, new Entry<>(value, weight));
        retainedBytes = addSaturating(retainedBytes, weight);
        evictDownToLocked(maxEntries, maxRetainedBytes, true, batch);
        return true;
    }

    private int evictDownToLocked(int targetSize, long targetBytes,
                                  boolean capacityReasons, RemovalBatch<K, V> batch) {
        int evicted = 0;
        while (!cache.isEmpty() && (cache.size() > targetSize || retainedBytes > targetBytes)) {
            Iterator<Map.Entry<K, Entry<V>>> it = cache.entrySet().iterator();
            Map.Entry<K, Entry<V>> eldest = it.next();
            RemovalReason reason = !capacityReasons ? RemovalReason.TRIM
                    : cache.size() > targetSize ? RemovalReason.CAPACITY_ENTRIES
                    : RemovalReason.CAPACITY_BYTES;
            it.remove();
            afterRemovalLocked(eldest.getValue().weight());
            evictions++;
            evicted++;
            addToBatch(batch, eldest.getKey(), eldest.getValue().value(), reason);
        }
        return evicted;
    }

    private void drainLocked(RemovalReason reason, RemovalBatch<K, V> batch) {
        if (cache.isEmpty()) return;
        if (batch != null) {
            for (Map.Entry<K, Entry<V>> e : cache.entrySet()) {
                batch.add(e.getKey(), e.getValue().value(), reason);
            }
        }
        cache.clear();
        retainedBytes = 0;
    }

    /** Adjusts the retained estimate after an entry has already left
     *  the map. If the estimate had saturated, subtraction cannot be
     *  trusted, so it is recomputed from what actually remains. */
    private void afterRemovalLocked(long removedWeight) {
        if (retainedBytes == Long.MAX_VALUE) {
            long sum = 0;
            for (Entry<V> e : cache.values()) sum = addSaturating(sum, e.weight());
            retainedBytes = sum;
        } else {
            retainedBytes = Math.max(0L, retainedBytes - removedWeight);
        }
    }

    private static long addSaturating(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    private RemovalBatch<K, V> newBatch() {
        return listener == null ? null : new RemovalBatch<>();
    }

    private void addToBatch(RemovalBatch<K, V> batch, K key, V value, RemovalReason reason) {
        if (batch != null) batch.add(key, value, reason);
    }

    /** Delivers notifications outside the lock; listener failures are
     *  counted, never propagated into the caller's put/remove/clear. */
    private void notifyRemoved(RemovalBatch<K, V> batch) {
        if (batch == null || batch.entries == null) return;
        long failures = 0;
        for (Removed<K, V> r : batch.entries) {
            try {
                listener.onRemoval(r.key(), r.value(), r.reason());
            } catch (RuntimeException e) {
                failures++;
            }
        }
        if (failures > 0) {
            synchronized (this) {
                listenerFailures += failures;
            }
        }
    }
}
