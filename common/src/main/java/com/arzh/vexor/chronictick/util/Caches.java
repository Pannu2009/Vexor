package com.arzh.vexor.chronictick.util;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Small explicit caches for repeated lookups (spec sections 4.2, 6.1,
 * 6.3). Two shapes only, chosen by access pattern:
 *
 * <ul>
 *   <li>{@link LastAccess} — the single most recent entry. Chunk/section
 *       access inside one tick phase overwhelmingly re-asks for the same
 *       cell, so one slot with an equality check beats a hash map and
 *       allocates nothing.</li>
 *   <li>{@link Bounded} — a capacity-capped LRU for shape/property
 *       answers keyed by state. The cap is mandatory: an unbounded cache
 *       keyed by world-derived values is a memory leak wearing a
 *       performance costume.</li>
 * </ul>
 *
 * <p>Both expose hit/miss counters and an explicit {@code invalidate}
 * so callers can wire the invalidation events the spec demands (chunk
 * unload, neighbour change, dimension change). Cache keys must capture
 * everything the cached answer depends on; that is the caller's
 * contract and a parity bug when violated. Neither type is thread-safe.
 */
public final class Caches {

    private Caches() {
    }

    /** Single-entry cache keyed by equality. */
    public static final class LastAccess<K, V> {
        private K key;
        private V value;
        private boolean present;
        private long hits;
        private long misses;

        /** Cached value for {@code lookupKey}, or null on a miss. */
        public V get(K lookupKey) {
            if (present && Objects.equals(key, lookupKey)) {
                hits++;
                return value;
            }
            misses++;
            return null;
        }

        public void put(K newKey, V newValue) {
            key = newKey;
            value = newValue;
            present = true;
        }

        /** Get-or-compute; the supplier runs only on a miss. */
        public V computeIfAbsent(K lookupKey, Function<K, V> supplier) {
            V cached = get(lookupKey);
            if (cached != null) {
                return cached;
            }
            V computed = supplier.apply(lookupKey);
            put(lookupKey, computed);
            return computed;
        }

        public void invalidate() {
            key = null;
            value = null;
            present = false;
        }

        public boolean isPresent() {
            return present;
        }

        public long hits() {
            return hits;
        }

        public long misses() {
            return misses;
        }
    }

    /** Capacity-capped least-recently-used cache. */
    public static final class Bounded<K, V> {
        private final int capacity;
        private final LinkedHashMap<K, V> entries;
        private long hits;
        private long misses;

        public Bounded(int capacity) {
            if (capacity <= 0) {
                throw new IllegalArgumentException("capacity must be positive");
            }
            this.capacity = capacity;
            this.entries = new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                    return size() > Bounded.this.capacity;
                }
            };
        }

        public V get(K key) {
            V value = entries.get(key);
            if (value != null) {
                hits++;
            } else {
                misses++;
            }
            return value;
        }

        public void put(K key, V value) {
            entries.put(Objects.requireNonNull(key), Objects.requireNonNull(value));
        }

        public V computeIfAbsent(K key, Function<K, V> supplier) {
            V value = get(key);
            if (value != null) {
                return value;
            }
            V computed = Objects.requireNonNull(supplier.apply(key));
            put(key, computed);
            return computed;
        }

        public void invalidate(K key) {
            entries.remove(key);
        }

        public void invalidateAll() {
            entries.clear();
        }

        public int size() {
            return entries.size();
        }

        public int capacity() {
            return capacity;
        }

        public long hits() {
            return hits;
        }

        public long misses() {
            return misses;
        }

        /** Hit fraction in [0, 1]; 0 when nothing has been asked yet. */
        public double hitRate() {
            long total = hits + misses;
            return total == 0 ? 0.0 : (double) hits / total;
        }
    }
}
