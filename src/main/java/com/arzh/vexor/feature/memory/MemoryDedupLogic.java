package com.arzh.vexor.feature.memory;

import java.util.Iterator;
import java.util.LinkedHashMap;

/**
 * Pure, bounded string-interning cache: equal strings handed to
 * {@link #intern(String)} return one canonical instance while that value
 * stays resident, so callers can share a single copy instead of keeping
 * duplicates alive.
 *
 * <p>Unlike {@link String#intern()}, nothing here touches the JVM-wide
 * string pool: the cache is instance-scoped, holds at most {@code capacity}
 * entries, refuses to retain strings longer than {@code maxLength} (so its
 * retained payload is bounded by roughly {@code capacity * maxLength}
 * chars plus map overhead), evicts least-recently-used entries first, and
 * can be {@link #clear() cleared} with the feature that owns it. Once a
 * value is evicted or cleared, interning it again may return a different
 * instance; identity is only guaranteed while resident.
 *
 * <p>All methods are synchronized, so one instance may be shared across
 * threads. That makes this suitable for load-time / registration-time
 * names (resource paths, keys, identifiers); it is not intended as a
 * per-frame hot-path lookup.
 */
public final class MemoryDedupLogic {
    /** Default entry bound; enough for load-time name sets without growing unchecked. */
    public static final int DEFAULT_CAPACITY = 4096;
    /** Default per-string bound; longer strings pass through uncached. */
    public static final int DEFAULT_MAX_LENGTH = 256;

    /** Point-in-time counters. {@code bypassed} counts non-null strings
     *  returned uncached for exceeding {@code maxLength}. */
    public record Stats(long hits, long misses, long evictions, long bypassed,
                        int size, int capacity) {}

    private final int capacity;
    private final int maxLength;
    // Access-order map: get() refreshes recency, iteration starts at the
    // least-recently-used entry. Key and value are the same instance, so
    // each resident string is stored exactly once.
    private final LinkedHashMap<String, String> cache;
    private long hits;
    private long misses;
    private long evictions;
    private long bypassed;

    public MemoryDedupLogic() {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_LENGTH);
    }

    /**
     * @param capacity maximum resident entries; must be &gt;= 1
     * @param maxLength maximum length of a cacheable string; must be &gt;= 0
     *                  (0 caches only the empty string)
     */
    public MemoryDedupLogic(int capacity, int maxLength) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1: " + capacity);
        if (maxLength < 0) throw new IllegalArgumentException("maxLength must be >= 0: " + maxLength);
        this.capacity = capacity;
        this.maxLength = maxLength;
        // Do not pre-size to a huge requested capacity; let the map grow.
        this.cache = new LinkedHashMap<>(Math.min(capacity, 1024), 0.75f, true);
    }

    /**
     * Returns the canonical resident instance equal to {@code value},
     * retaining {@code value} itself if this is its first sighting.
     * {@code null} passes through as {@code null}; strings longer than
     * {@code maxLength} pass through uncached (and uncounted as hit/miss),
     * so a stream of long unique strings cannot grow or churn the cache.
     */
    public synchronized String intern(String value) {
        if (value == null) return null;
        if (value.length() > maxLength) {
            bypassed++;
            return value;
        }
        String existing = cache.get(value);
        if (existing != null) {
            hits++;
            return existing;
        }
        misses++;
        if (cache.size() >= capacity) {
            Iterator<String> eldest = cache.keySet().iterator();
            eldest.next();
            eldest.remove();
            evictions++;
        }
        cache.put(value, value);
        return value;
    }

    /** Whether an equal string is currently resident. Does not affect
     *  recency or counters. */
    public synchronized boolean contains(String value) {
        return value != null && value.length() <= maxLength && cache.containsKey(value);
    }

    /** Drops all resident entries. Counters are retained; they describe
     *  the cache's lifetime, not the current contents. */
    public synchronized void clear() {
        cache.clear();
    }

    public synchronized int size() {
        return cache.size();
    }

    public int capacity() {
        return capacity;
    }

    public int maxLength() {
        return maxLength;
    }

    public synchronized Stats stats() {
        return new Stats(hits, misses, evictions, bypassed, cache.size(), capacity);
    }
}
