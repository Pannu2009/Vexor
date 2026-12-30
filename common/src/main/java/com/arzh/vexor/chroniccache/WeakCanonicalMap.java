package com.arzh.vexor.chroniccache;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Hash-consing table that keeps ONE canonical value per equal key, without
 * retaining anything by itself: both keys and values are held weakly, so an
 * entry lives exactly as long as some real owner (a baked model, a block
 * state, a resource location) still holds the canonical instance. Once the
 * last owner drops it, the entry is expunged and the memory is reclaimable
 * instead of being pinned by a static map until the next resource reload.
 *
 * <p>For sharing to actually happen the canonical value should (directly or
 * transitively) reference its key, or the caller should keep the key alive;
 * otherwise the key may be collected and a later equal key simply creates a
 * fresh canonical value. That is always correct, just less sharing.
 *
 * <p>Bounded: at most {@code maxEntries} entries are stored. When the table
 * is full (after expunging dead entries) new values pass through unstored
 * rather than growing without limit; callers get a correct, merely
 * unshared, instance. Thread-safe: hits are lock-free, only first-time
 * inserts take the insert lock, and factories run outside that lock.
 *
 * <p>Only for immutable keys/values whose {@code equals}/{@code hashCode}
 * never change while stored. Never canonicalise mutable gameplay state.
 */
public final class WeakCanonicalMap<K, V> {

    /** Weak key with a cached hash, so lookup still works after clearing. */
    private static final class WeakKey<K> extends WeakReference<K> {
        private final int hash;

        WeakKey(K key, ReferenceQueue<? super K> queue) {
            super(key, queue);
            this.hash = key.hashCode();
        }

        /** Lookup-only key: not registered with a queue, never stored. */
        WeakKey(K key) {
            super(key);
            this.hash = key.hashCode();
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof WeakKey<?> that)) {
                return false;
            }
            Object mine = get();
            Object theirs = that.get();
            return mine != null && mine.equals(theirs);
        }
    }

    // The table holds each WeakKey wrapper strongly; only its referent
    // (and the value) are weak, so content-key wrappers around a shared
    // array/shape stay usable for lookups while that data is alive.
    private final ConcurrentHashMap<WeakKey<K>, WeakReference<V>> entries =
            new ConcurrentHashMap<>();
    private final ReferenceQueue<K> deadKeys = new ReferenceQueue<>();
    private final Object insertLock = new Object();
    private final int maxEntries;
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong passedThrough = new AtomicLong();

    public WeakCanonicalMap(int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries");
        }
        this.maxEntries = maxEntries;
    }

    /** Canonical value for {@code key}, or null if none is currently alive. */
    public V get(K key) {
        Objects.requireNonNull(key);
        WeakReference<V> ref = entries.get(new WeakKey<>(key));
        V value = ref == null ? null : ref.get();
        if (value != null) {
            hits.incrementAndGet();
        }
        return value;
    }

    /**
     * Returns the live canonical value for {@code key}, creating and storing
     * one via {@code factory} if there is none. Racing creators may both run
     * the factory; the loser discards its instance and returns the winner's,
     * so every caller still observes one shared instance. When the table is
     * full the created value is returned unstored (passthrough).
     */
    public V canonicalize(K key, Supplier<? extends V> factory) {
        Objects.requireNonNull(factory);
        V existing = get(key);
        if (existing != null) {
            return existing;
        }
        V created = Objects.requireNonNull(factory.get(), "factory returned null");
        return store(key, created);
    }

    /**
     * Stores {@code value} as the canonical value for {@code key} unless a
     * live one already exists; returns whichever instance is canonical.
     * When the table is full, {@code value} is returned unstored.
     */
    public V putIfAbsentCanonical(K key, V value) {
        Objects.requireNonNull(value);
        V existing = get(key);
        return existing != null ? existing : store(key, value);
    }

    private V store(K key, V value) {
        synchronized (insertLock) {
            expungeDeadKeys();
            WeakKey<K> lookup = new WeakKey<>(key);
            WeakReference<V> ref = entries.get(lookup);
            V existing = ref == null ? null : ref.get();
            if (existing != null) {
                hits.incrementAndGet();
                return existing;
            }
            if (ref == null && entries.size() >= maxEntries) {
                // Reclaim entries whose value died but whose key is still
                // held elsewhere before giving up on storing this one.
                expungeDeadValues();
                if (entries.size() >= maxEntries) {
                    passedThrough.incrementAndGet();
                    return value;
                }
            }
            // Replacing a dead-value entry reuses its slot, so the bound
            // only needs checking for genuinely new keys (above).
            entries.put(new WeakKey<>(key, deadKeys), new WeakReference<>(value));
            return value;
        }
    }

    /** Live entry count; expunges dead entries first. */
    public int size() {
        synchronized (insertLock) {
            expungeDeadKeys();
            expungeDeadValues();
            return entries.size();
        }
    }

    public int maxEntries() {
        return maxEntries;
    }

    /** Lookups that returned an already-canonical instance. */
    public long hitCount() {
        return hits.get();
    }

    /** Values returned unstored because the table was at its bound. */
    public long passedThroughCount() {
        return passedThrough.get();
    }

    /**
     * Drops entries until at most {@code fraction * maxEntries} remain
     * (fraction clamped to [0,1]). Which entries go is arbitrary: instances
     * already handed out stay valid, later lookups may create a fresh
     * canonical instance instead of reusing a dropped one.
     */
    public void trimToFraction(double fraction) {
        double f = Math.max(0.0, Math.min(1.0, fraction));
        int target = (int) (maxEntries * f);
        synchronized (insertLock) {
            expungeDeadKeys();
            expungeDeadValues();
            var it = entries.keySet().iterator();
            while (entries.size() > target && it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    /** Full clear for resource reload / world change. Handed-out instances stay valid. */
    public void clear() {
        synchronized (insertLock) {
            entries.clear();
            while (deadKeys.poll() != null) {
                // drain
            }
        }
    }

    /** Caller must hold insertLock. */
    private void expungeDeadKeys() {
        Reference<? extends K> dead;
        while ((dead = deadKeys.poll()) != null) {
            // Identity equals on the cleared WeakKey removes exactly itself.
            entries.remove(dead);
        }
    }

    /** Caller must hold insertLock. */
    private void expungeDeadValues() {
        entries.values().removeIf(ref -> ref.get() == null);
    }
}
