package com.arzh.vexor.chroniccache;

import java.util.Objects;

/**
 * Hash-consing for immutable values: equal values collapse to one canonical
 * instance, so duplicates can be GC'd and identity comparison works.
 *
 * <p>Backed by {@link WeakCanonicalMap}: the canonical instance is held
 * weakly, so it is retained only while a real owner holds it — this cache
 * never pins data by itself. Bounded: once {@code maxEntries} live entries
 * are stored, new values pass through uncanonicalised rather than growing
 * without limit. Implements {@link Trimable} so the registry / ChronicBrain
 * can shrink it under memory pressure; trimming never invalidates instances
 * already handed out, it only means a later equal value may become a new
 * canonical instance.
 *
 * <p>Only for immutable values; never canonicalise mutable gameplay state.
 * Values with identity {@code equals} (arrays) need a content key instead —
 * see {@link WeakCanonicalMap}.
 */
public final class DedupCache<T> implements Trimable {
    private final String name;
    private final WeakCanonicalMap<T, T> canonical;

    public DedupCache(int maxEntries) {
        this("dedup", maxEntries);
    }

    public DedupCache(String name, int maxEntries) {
        this.name = Objects.requireNonNull(name);
        this.canonical = new WeakCanonicalMap<>(maxEntries);
    }

    /** The one shared instance equal to {@code value} (or {@code value} itself). */
    public T intern(T value) {
        Objects.requireNonNull(value);
        return canonical.putIfAbsentCanonical(value, value);
    }

    public int size() {
        return canonical.size();
    }

    public int maxEntries() {
        return canonical.maxEntries();
    }

    /** Intern calls that returned an already-canonical instance. */
    public long dedupedCount() {
        return canonical.hitCount();
    }

    /** Values passed through unstored because the bound was reached. */
    public long passedThroughCount() {
        return canonical.passedThroughCount();
    }

    /** Full clear for resource reload / world change. Previously returned instances stay valid. */
    public void clear() {
        canonical.clear();
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public void trimToFraction(double fraction) {
        canonical.trimToFraction(fraction);
    }

    @Override
    public void clearSoftCaches() {
        clear();
    }

    @Override
    public CacheMetrics metrics() {
        int entries = canonical.size();
        return new CacheMetrics(canonical.hitCount(), 0, 0, 0, 0,
                entries, canonical.maxEntries(), entries, canonical.maxEntries());
    }
}
