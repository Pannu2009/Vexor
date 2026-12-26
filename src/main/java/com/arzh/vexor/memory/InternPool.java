package com.arzh.vexor.memory;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Canonicalises immutable values by key: equal keys share one instance
 * for the pool's lifetime. At capacity the pool refuses new keys and the
 * caller keeps its own instance (fail-open: identity sharing is an
 * optimisation, never a correctness requirement). Existing canonical
 * instances are never evicted, so identity already handed out stays valid.
 */
public final class InternPool<K, V> {
    private final int capacity;
    private final Map<K, V> canonical = new HashMap<>();
    private boolean enabled = true;
    private long hits, misses, refusals;

    public InternPool(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1");
        this.capacity = capacity;
    }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isEnabled() { return enabled; }

    public V intern(K key, Supplier<V> factory) {
        Objects.requireNonNull(key); Objects.requireNonNull(factory);
        if (!enabled) return factory.get();
        V existing = canonical.get(key);
        if (existing != null) { hits++; return existing; }
        misses++;
        V created = Objects.requireNonNull(factory.get(), "factory returned null");
        if (canonical.size() >= capacity) { refusals++; return created; }
        canonical.put(key, created);
        return created;
    }

    public int size() { return canonical.size(); }
    public int capacity() { return capacity; }
    public long hits() { return hits; }
    public long misses() { return misses; }
    public long refusals() { return refusals; }
    /** Bytes saved estimate: shared instances avoided, caller supplies unit size. */
    public long estimatedBytesSaved(long bytesPerInstance) { return hits * bytesPerInstance; }
    public void clear() { canonical.clear(); }
}
