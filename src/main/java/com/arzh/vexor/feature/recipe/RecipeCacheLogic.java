package com.arzh.vexor.feature.recipe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Pure bounded LRU cache for recipe lookups, with key invalidation.
 *
 * <p>Own code, no Minecraft (or any other) dependencies: keys and values are
 * opaque to this class. A caller typically keys by recipe type plus an input
 * fingerprint (see {@link #fingerprint(String...)}) and stores the matched
 * recipe (or a "no match" sentinel of its own choosing; {@code null} values
 * are never stored). All operations are O(1) except the bulk invalidations
 * and {@link #keysLruToMru()}, which are linear in what they touch.
 *
 * <p>Semantics:
 * <ul>
 *   <li>At most {@code maxEntries} entries are held. Inserting past the bound
 *       evicts the least-recently-used entry. {@code get} and {@code put}
 *       both count as use; {@code peek} and {@code containsKey} do not.</li>
 *   <li>{@code maxEntries == 0} disables storage: every lookup misses and
 *       {@code getOrCompute} computes every time. Negative bounds are
 *       rejected.</li>
 *   <li>Null keys and null values are never stored and never throw; lookups
 *       for them simply miss / no-op.</li>
 *   <li>Invalidation is by single key, by key collection, by key predicate,
 *       wholesale ({@link #clear()}), or by generation
 *       ({@link #bumpGeneration()}), the last being the recipe-reload case:
 *       it drops everything and makes any fill computed against the old
 *       generation unstorable via {@link #put(Object, Object, long)} and
 *       {@link #getOrCompute(Object, Supplier)}.</li>
 * </ul>
 *
 * <p>Not thread-safe. Confine an instance to one thread (e.g. the server
 * thread) or synchronize externally; there is deliberately no lock overhead
 * or concurrent-map behaviour to reason about on the hot path.
 */
public final class RecipeCacheLogic<K, V> {

    /** Immutable counters snapshot. Evictions and invalidations are disjoint. */
    public record Stats(long hits, long misses, long puts,
                        long evictions, long invalidations) {}

    private static final class Node<K, V> {
        final K key;
        V value;
        Node<K, V> prev; // toward least-recently-used
        Node<K, V> next; // toward most-recently-used

        Node(K key, V value) {
            this.key = key;
            this.value = value;
        }
    }

    private final Map<K, Node<K, V>> byKey;
    private Node<K, V> lru; // head
    private Node<K, V> mru; // tail
    private int maxEntries;
    private long generation;
    private long hits;
    private long misses;
    private long puts;
    private long evictions;
    private long invalidations;

    public RecipeCacheLogic(int maxEntries) {
        if (maxEntries < 0) {
            throw new IllegalArgumentException("maxEntries must be >= 0: " + maxEntries);
        }
        this.maxEntries = maxEntries;
        // Cap the initial table so a huge configured bound allocates lazily.
        this.byKey = new HashMap<>(Math.min(Math.max(maxEntries, 1), 1024));
    }

    // ---- lookup -----------------------------------------------------------

    /** Returns the cached value or {@code null}; a hit becomes most-recently-used. */
    public V get(K key) {
        Node<K, V> node = key == null ? null : byKey.get(key);
        if (node == null) {
            if (key != null) misses++;
            return null;
        }
        hits++;
        moveToMru(node);
        return node.value;
    }

    /** Like {@link #get} but does not affect recency and does not count stats. */
    public V peek(K key) {
        Node<K, V> node = key == null ? null : byKey.get(key);
        return node == null ? null : node.value;
    }

    /** Presence check; does not affect recency and does not count stats. */
    public boolean containsKey(K key) {
        return key != null && byKey.containsKey(key);
    }

    /**
     * Returns the cached value, otherwise computes, stores (if non-null and
     * the generation did not change while computing) and returns it.
     * A null supplier, or a supplier returning null, yields {@code null} and
     * stores nothing, so "no recipe matched" is recomputed unless the caller
     * caches its own sentinel. Supplier exceptions propagate and store nothing.
     * The supplier must not recursively compute the same key.
     */
    public V getOrCompute(K key, Supplier<? extends V> supplier) {
        V cached = get(key);
        if (cached != null || key == null || supplier == null) return cached;
        long generationAtStart = generation;
        V computed = supplier.get();
        if (computed != null && generation == generationAtStart) {
            put(key, computed);
        }
        return computed;
    }

    // ---- insertion --------------------------------------------------------

    /**
     * Stores {@code value} under {@code key} as most-recently-used, evicting
     * least-recently-used entries until within bound. Returns the previous
     * value for the key, or {@code null}. No-op (returns {@code null}) for a
     * null key/value or a disabled (zero-bound) cache.
     */
    public V put(K key, V value) {
        if (key == null || value == null || maxEntries == 0) return null;
        puts++;
        Node<K, V> node = byKey.get(key);
        if (node != null) {
            V previous = node.value;
            node.value = value;
            moveToMru(node);
            return previous;
        }
        node = new Node<>(key, value);
        byKey.put(key, node);
        linkAtMru(node);
        evictOverflow();
        return null;
    }

    /**
     * Generation-guarded {@link #put}: stores only if {@code expectedGeneration}
     * is still current, so a result computed before a recipe reload cannot
     * repopulate the cache afterwards. Returns whether it stored.
     */
    public boolean put(K key, V value, long expectedGeneration) {
        if (expectedGeneration != generation) return false;
        if (key == null || value == null || maxEntries == 0) return false;
        put(key, value);
        return true;
    }

    /** Current generation; capture before a deferred fill, pass to the guarded put. */
    public long generation() {
        return generation;
    }

    // ---- invalidation -----------------------------------------------------

    /** Removes one key. Returns whether an entry was present. */
    public boolean invalidate(K key) {
        Node<K, V> node = key == null ? null : byKey.remove(key);
        if (node == null) return false;
        unlink(node);
        invalidations++;
        return true;
    }

    /** Removes every listed key that is present. Returns how many were removed. */
    public int invalidateAll(Collection<? extends K> keys) {
        if (keys == null || keys.isEmpty()) return 0;
        int removed = 0;
        for (K key : keys) {
            if (key != null && invalidate(key)) removed++;
        }
        return removed;
    }

    /**
     * Removes every entry whose key matches {@code keyPredicate} (e.g. all
     * keys for one recipe type). Returns how many were removed. Matching keys
     * are collected before any removal, so a throwing predicate removes
     * nothing. A null predicate removes nothing.
     */
    public int invalidateIf(Predicate<? super K> keyPredicate) {
        if (keyPredicate == null || byKey.isEmpty()) return 0;
        List<K> doomed = new ArrayList<>();
        for (Node<K, V> node = lru; node != null; node = node.next) {
            if (keyPredicate.test(node.key)) doomed.add(node.key);
        }
        for (K key : doomed) invalidate(key);
        return doomed.size();
    }

    /** Drops all entries without changing the generation. Returns how many were dropped. */
    public int clear() {
        int removed = byKey.size();
        byKey.clear();
        lru = mru = null;
        invalidations += removed;
        return removed;
    }

    /**
     * Recipe-reload invalidation: drops all entries and advances the
     * generation, invalidating every previously captured generation token.
     * Returns the new generation.
     */
    public long bumpGeneration() {
        clear();
        return ++generation;
    }

    // ---- bounds / inspection ----------------------------------------------

    /**
     * Changes the bound, immediately evicting least-recently-used entries if
     * the cache is now over it (resizing to 0 empties it). Returns how many
     * entries were evicted. Negative bounds are rejected and change nothing.
     */
    public int resize(int newMaxEntries) {
        if (newMaxEntries < 0) {
            throw new IllegalArgumentException("maxEntries must be >= 0: " + newMaxEntries);
        }
        maxEntries = newMaxEntries;
        return evictOverflow();
    }

    public int size() {
        return byKey.size();
    }

    public int maxEntries() {
        return maxEntries;
    }

    public boolean isEmpty() {
        return byKey.isEmpty();
    }

    /** Snapshot of keys, least- to most-recently-used. Safe to pass to {@link #invalidateAll}. */
    public List<K> keysLruToMru() {
        List<K> keys = new ArrayList<>(byKey.size());
        for (Node<K, V> node = lru; node != null; node = node.next) {
            keys.add(node.key);
        }
        return List.copyOf(keys);
    }

    public Stats stats() {
        return new Stats(hits, misses, puts, evictions, invalidations);
    }

    public void resetStats() {
        hits = misses = puts = evictions = invalidations = 0;
    }

    // ---- key helper -------------------------------------------------------

    /**
     * Builds an unambiguous string key from parts (e.g. recipe type, then one
     * part per input slot) using length-prefixing, so {@code ("ab", "c")} and
     * {@code ("a", "bc")} cannot collide. A null part counts as empty; a null
     * or empty parts array yields the empty string. Order is significant:
     * callers with unordered inputs must sort/canonicalise before calling.
     */
    public static String fingerprint(String... parts) {
        if (parts == null || parts.length == 0) return "";
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            String p = part == null ? "" : part;
            out.append(p.length()).append(':').append(p).append(';');
        }
        return out.toString();
    }

    // ---- internals --------------------------------------------------------

    /** Evicts LRU entries until within bound. Returns how many were evicted. */
    private int evictOverflow() {
        int evicted = 0;
        while (byKey.size() > maxEntries && lru != null) {
            Node<K, V> eldest = lru;
            byKey.remove(eldest.key);
            unlink(eldest);
            evicted++;
        }
        evictions += evicted;
        return evicted;
    }

    private void linkAtMru(Node<K, V> node) {
        node.prev = mru;
        node.next = null;
        if (mru != null) {
            mru.next = node;
        } else {
            lru = node;
        }
        mru = node;
    }

    private void unlink(Node<K, V> node) {
        if (node.prev != null) {
            node.prev.next = node.next;
        } else {
            lru = node.next;
        }
        if (node.next != null) {
            node.next.prev = node.prev;
        } else {
            mru = node.prev;
        }
        node.prev = node.next = null;
    }

    private void moveToMru(Node<K, V> node) {
        if (node == mru) return;
        unlink(node);
        linkAtMru(node);
    }
}
