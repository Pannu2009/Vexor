package com.arzh.vexor.chronictick.ai;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Bounded, tick-TTL cache for pathfinding node evaluations.
 *
 * <p>Pathfinding repeatedly asks the same questions ("can this mob stand
 * here, and at what cost?") for the same cells. This cache memoises the
 * answer per cell for a caller-chosen number of ticks, keyed also by a
 * {@code profile} id so different mob sizes/abilities never share entries.
 * The stored value is generic: a cost, a walkability verdict, a node object,
 * or an explicit "blocked" marker for negative caching.
 *
 * <p>Design choices, all deliberate:
 * <ul>
 *   <li>Expiry is measured in game ticks, not wall time, so behaviour is
 *       deterministic and pauses with the game. An entry stored at tick T
 *       with TTL N is valid for ticks T .. T+N-1 and expired at T+N.</li>
 *   <li>Capacity is hard-bounded. When full, expired entries are purged
 *       first; only then is the least-recently-used live entry evicted.</li>
 *   <li>{@link #invalidateBox} drops a region when blocks change, so a
 *       placed wall is not walked through on stale data.</li>
 * </ul>
 *
 * <p>Not thread-safe; confine to the tick thread (or one cache per thread).
 */
public final class PathNodeCache<V> {

    /** Cache key: a cell plus the pathing profile that evaluated it. */
    public record NodeKey(int x, int y, int z, int profile) {
        public NodeKey(int x, int y, int z) {
            this(x, y, z, 0);
        }
    }

    /** Cumulative counters since construction (or the last {@link #clear()}). */
    public record Stats(long hits, long misses, long expiredOnRead,
                        long evictions, long invalidations) {
    }

    private record Slot<V>(V value, long expiresAtTick) {
    }

    private final int maxEntries;
    private final long defaultTtlTicks;
    /** Access-order map: iteration order is least-recently-used first. */
    private final LinkedHashMap<NodeKey, Slot<V>> entries;

    private long hits;
    private long misses;
    private long expiredOnRead;
    private long evictions;
    private long invalidations;

    /**
     * @param maxEntries      hard capacity, at least 1
     * @param defaultTtlTicks TTL used by {@link #put(NodeKey, Object, long)}, at least 1
     */
    public PathNodeCache(int maxEntries, long defaultTtlTicks) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be >= 1: " + maxEntries);
        }
        if (defaultTtlTicks < 1L) {
            throw new IllegalArgumentException("defaultTtlTicks must be >= 1: " + defaultTtlTicks);
        }
        this.maxEntries = maxEntries;
        this.defaultTtlTicks = defaultTtlTicks;
        this.entries = new LinkedHashMap<>(16, 0.75f, true);
    }

    // ------------------------------------------------------------------- read

    /** Returns the cached value if present and unexpired at {@code tick}. */
    public Optional<V> get(NodeKey key, long tick) {
        Objects.requireNonNull(key, "key");
        Slot<V> slot = entries.get(key);
        if (slot == null) {
            misses++;
            return Optional.empty();
        }
        if (tick >= slot.expiresAtTick()) {
            entries.remove(key);
            expiredOnRead++;
            misses++;
            return Optional.empty();
        }
        hits++;
        return Optional.of(slot.value());
    }

    /**
     * Returns the cached value, or computes, stores (with {@code ttlTicks})
     * and returns it. A null computed value is returned but never stored, so
     * transient failures are retried next time. {@code ttlTicks <= 0} also
     * skips storing.
     */
    public V getOrCompute(NodeKey key, long tick, long ttlTicks, Supplier<? extends V> compute) {
        Objects.requireNonNull(compute, "compute");
        Optional<V> cached = get(key, tick);
        if (cached.isPresent()) {
            return cached.get();
        }
        V value = compute.get();
        if (value != null && ttlTicks > 0L) {
            put(key, value, tick, ttlTicks);
        }
        return value;
    }

    /** As above, using the cache's default TTL. */
    public V getOrCompute(NodeKey key, long tick, Supplier<? extends V> compute) {
        return getOrCompute(key, tick, defaultTtlTicks, compute);
    }

    // ------------------------------------------------------------------ write

    /** Stores {@code value} with the default TTL. Null values are rejected. */
    public void put(NodeKey key, V value, long tick) {
        put(key, value, tick, defaultTtlTicks);
    }

    /**
     * Stores {@code value} valid until {@code tick + ttlTicks} (exclusive).
     * A non-positive TTL stores nothing and drops any existing entry, which
     * makes "ttl 0" a safe way to say "do not cache this".
     */
    public void put(NodeKey key, V value, long tick, long ttlTicks) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        if (ttlTicks <= 0L) {
            entries.remove(key);
            return;
        }
        boolean isNew = !entries.containsKey(key);
        if (isNew && entries.size() >= maxEntries) {
            purgeExpired(tick);
            while (entries.size() >= maxEntries) {
                evictLeastRecentlyUsed();
            }
        }
        entries.put(key, new Slot<>(value, tick + ttlTicks));
    }

    // ------------------------------------------------------------- invalidation

    /** Drops one entry. Returns true if one was present. */
    public boolean invalidate(NodeKey key) {
        Objects.requireNonNull(key, "key");
        if (entries.remove(key) != null) {
            invalidations++;
            return true;
        }
        return false;
    }

    /**
     * Drops every entry whose cell lies in the inclusive axis-aligned box,
     * across all profiles. Call this when blocks in the box change.
     * Returns how many entries were dropped.
     */
    public int invalidateBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        int loX = Math.min(minX, maxX), hiX = Math.max(minX, maxX);
        int loY = Math.min(minY, maxY), hiY = Math.max(minY, maxY);
        int loZ = Math.min(minZ, maxZ), hiZ = Math.max(minZ, maxZ);
        int dropped = 0;
        Iterator<NodeKey> it = entries.keySet().iterator();
        while (it.hasNext()) {
            NodeKey key = it.next();
            if (key.x() >= loX && key.x() <= hiX
                    && key.y() >= loY && key.y() <= hiY
                    && key.z() >= loZ && key.z() <= hiZ) {
                it.remove();
                dropped++;
            }
        }
        invalidations += dropped;
        return dropped;
    }

    /** Removes all entries already expired at {@code tick}; returns the count. */
    public int purgeExpired(long tick) {
        int dropped = 0;
        Iterator<Map.Entry<NodeKey, Slot<V>>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            if (tick >= it.next().getValue().expiresAtTick()) {
                it.remove();
                dropped++;
            }
        }
        return dropped;
    }

    /** Empties the cache and resets the counters. */
    public void clear() {
        entries.clear();
        hits = misses = expiredOnRead = evictions = invalidations = 0L;
    }

    // ---------------------------------------------------------------- queries

    /** Stored entries, including any not yet purged after expiry. */
    public int size() {
        return entries.size();
    }

    public int maxEntries() {
        return maxEntries;
    }

    public Stats stats() {
        return new Stats(hits, misses, expiredOnRead, evictions, invalidations);
    }

    // --------------------------------------------------------------- internals

    private void evictLeastRecentlyUsed() {
        Iterator<NodeKey> it = entries.keySet().iterator();
        if (it.hasNext()) {
            it.next();
            it.remove();
            evictions++;
        }
    }
}
