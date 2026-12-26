package com.arzh.vexor.logic;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Bounded cache for recipe lookups, keyed by an input signature.
 * Negative results are cached (a miss is the expensive case).
 * Invalidation bumps a generation counter; stale entries are ignored
 * lazily instead of clearing the map. Fail-open: gate off or lookup
 * failure goes straight to the caller's direct function.
 */
public final class RecipeIndex<R> {
    /** Order-sensitive fingerprint of recipe inputs. */
    public record RecipeSignature(int[] itemIds, int[] counts) {
        public RecipeSignature {
            Objects.requireNonNull(itemIds); Objects.requireNonNull(counts);
            if (itemIds.length != counts.length) throw new IllegalArgumentException("ids/counts length mismatch");
            itemIds = itemIds.clone(); counts = counts.clone();
        }
        @Override public boolean equals(Object o) {
            return o instanceof RecipeSignature other
                && Arrays.equals(itemIds, other.itemIds) && Arrays.equals(counts, other.counts);
        }
        @Override public int hashCode() { return 31 * Arrays.hashCode(itemIds) + Arrays.hashCode(counts); }
    }

    private record Entry<R>(Optional<R> result, long generation) {}

    private final int capacity;
    private final LinkedHashMap<RecipeSignature, Entry<R>> cache;
    private long generation;
    private boolean enabled = true;
    private long hits, negativeHits, misses, evictions, failures;

    public RecipeIndex(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1");
        this.capacity = capacity;
        this.cache = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<RecipeSignature, Entry<R>> eldest) {
                boolean evict = size() > RecipeIndex.this.capacity;
                if (evict) evictions++;
                return evict;
            }
        };
    }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public void invalidateAll() { generation++; }
    public long generation() { return generation; }

    public Optional<R> resolveRecipe(RecipeSignature signature, Supplier<Optional<R>> direct) {
        Objects.requireNonNull(signature); Objects.requireNonNull(direct);
        if (!enabled) return direct.get();
        Entry<R> entry = cache.get(signature);
        if (entry != null && entry.generation() == generation) {
            if (entry.result().isPresent()) hits++; else negativeHits++;
            return entry.result();
        }
        misses++;
        Optional<R> result;
        try {
            result = Objects.requireNonNull(direct.get(), "direct lookup returned null");
        } catch (RuntimeException e) {
            failures++;
            throw e; // caller decides; cache never stores failures
        }
        cache.put(signature, new Entry<>(result, generation));
        return result;
    }

    public int size() { return cache.size(); }
    public long hits() { return hits; }
    public long negativeHits() { return negativeHits; }
    public long misses() { return misses; }
    public long evictions() { return evictions; }
    public long failures() { return failures; }
}
