package com.arzh.vexor.chronictick.world;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Clean-room block-state property cache.
 *
 * <p>A block state here is a block id plus a small set of named string
 * properties (for example {@code facing=north, powered=true}). The set of
 * distinct states in a world is finite and usually small, so this cache
 * leans on that:
 *
 * <ul>
 *   <li><b>Interning</b> - equal states are the same object. Property order in
 *       the input map does not matter; states are canonicalised (properties
 *       sorted by name) before lookup, so identity comparison and a
 *       precomputed hash are safe everywhere downstream.</li>
 *   <li><b>Fast property reads</b> - names/values live in parallel sorted
 *       arrays; a read is a binary search over a handful of entries, no map
 *       hashing per lookup.</li>
 *   <li><b>Transition cache</b> - {@code withProperty(state, name, value)}
 *       results are memoised, so toggling a lever or rotating a block does
 *       not rebuild maps and strings every tick.</li>
 *   <li><b>Derived-trait cache</b> - expensive per-state facts (opacity,
 *       collision, light, ...) are resolved once through a caller-supplied
 *       resolver and kept in a bounded LRU.</li>
 *   <li><b>Optional validation</b> - registering a property with its allowed
 *       values makes typos fail fast at intern time instead of silently
 *       creating a bogus state.</li>
 * </ul>
 *
 * <p>Not thread-safe; use from the tick thread or guard externally.
 */
public final class BlockStatePropertyCache {

    /** Derived per-state facts a caller may want resolved once and cached. */
    public record Traits(boolean opaque, boolean randomlyTicking, boolean hasCollision,
                         int lightEmission, boolean fluidPresent) {
        public Traits {
            if (lightEmission < 0 || lightEmission > 15) {
                throw new IllegalArgumentException("lightEmission out of 0..15: " + lightEmission);
            }
        }

        public static Traits plain() {
            return new Traits(false, false, true, 0, false);
        }
    }

    @FunctionalInterface
    public interface TraitResolver {
        Traits resolve(BlockState state);
    }

    /** An interned, immutable block state. Compare with {@code ==}. */
    public static final class BlockState {
        private final int id;
        private final String blockId;
        private final String[] names;   // sorted
        private final String[] values;  // parallel to names
        private final String canonical;
        private final int hash;
        private final Map<String, String> properties;

        private BlockState(int id, String blockId, String[] names, String[] values, String canonical) {
            this.id = id;
            this.blockId = blockId;
            this.names = names;
            this.values = values;
            this.canonical = canonical;
            this.hash = canonical.hashCode();
            Map<String, String> map = new TreeMap<>();
            for (int i = 0; i < names.length; i++) {
                map.put(names[i], values[i]);
            }
            this.properties = Collections.unmodifiableMap(map);
        }

        /** Stable id within the owning cache (insertion order, from 0). */
        public int id() {
            return id;
        }

        public String blockId() {
            return blockId;
        }

        /** Property value, or {@code null} if the state has no such property. */
        public String get(String property) {
            int i = Arrays.binarySearch(names, property);
            return i >= 0 ? values[i] : null;
        }

        public boolean has(String property) {
            return Arrays.binarySearch(names, property) >= 0;
        }

        public int propertyCount() {
            return names.length;
        }

        public String propertyNameAt(int index) {
            return names[index];
        }

        public String propertyValueAt(int index) {
            return values[index];
        }

        /** Unmodifiable, name-sorted view of all properties. */
        public Map<String, String> properties() {
            return properties;
        }

        /** Canonical form, e.g. {@code example:lever[facing=north,powered=true]}. */
        public String canonical() {
            return canonical;
        }

        @Override
        public boolean equals(Object other) {
            // Interning makes identity the normal path; canonical comparison
            // keeps equality correct even across two cache instances.
            return this == other
                    || (other instanceof BlockState that && canonical.equals(that.canonical));
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public String toString() {
            return canonical;
        }
    }

    public record Stats(int internedStates, int transitions, int cachedTraits,
                        long traitHits, long traitMisses) {
    }

    private final TraitResolver resolver;
    private final int maxCachedTraits;
    private final Map<String, Set<String>> allowedValues = new HashMap<>();
    private final Map<String, BlockState> interned = new HashMap<>();
    private final Map<String, BlockState> transitions = new HashMap<>();
    private final LinkedHashMap<Integer, Traits> traitCache;
    private int nextId;
    private long traitHits;
    private long traitMisses;

    public BlockStatePropertyCache(TraitResolver resolver, int maxCachedTraits) {
        this.resolver = Objects.requireNonNull(resolver, "resolver");
        if (maxCachedTraits < 1) {
            throw new IllegalArgumentException("maxCachedTraits < 1");
        }
        this.maxCachedTraits = maxCachedTraits;
        // Access-ordered map with eldest eviction = a small LRU.
        this.traitCache = new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, Traits> eldest) {
                return size() > BlockStatePropertyCache.this.maxCachedTraits;
            }
        };
    }

    public BlockStatePropertyCache(TraitResolver resolver) {
        this(resolver, 4096);
    }

    /** Cache whose traits are all {@link Traits#plain()}. */
    public BlockStatePropertyCache() {
        this(state -> Traits.plain(), 4096);
    }

    /**
     * Declare a property and its legal values. Once registered, interning a
     * state that uses the property with any other value is rejected.
     * Unregistered properties are accepted as-is.
     */
    public void registerProperty(String name, Set<String> values) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(values, "values");
        if (values.isEmpty()) {
            throw new IllegalArgumentException("property " + name + " needs at least one value");
        }
        allowedValues.put(name, Set.copyOf(values));
    }

    /** Return the single shared instance for this block + property set. */
    public BlockState intern(String blockId, Map<String, String> properties) {
        Objects.requireNonNull(blockId, "blockId");
        Objects.requireNonNull(properties, "properties");
        String[] names = properties.keySet().toArray(new String[0]);
        Arrays.sort(names);
        String[] values = new String[names.length];
        StringBuilder canonical = new StringBuilder(blockId).append('[');
        for (int i = 0; i < names.length; i++) {
            String value = Objects.requireNonNull(properties.get(names[i]),
                    "value for " + names[i]);
            validate(names[i], value);
            values[i] = value;
            if (i > 0) {
                canonical.append(',');
            }
            canonical.append(names[i]).append('=').append(value);
        }
        String key = canonical.append(']').toString();
        BlockState existing = interned.get(key);
        if (existing != null) {
            return existing;
        }
        BlockState created = new BlockState(nextId++, blockId, names, values, key);
        interned.put(key, created);
        return created;
    }

    /** State with no properties. */
    public BlockState intern(String blockId) {
        return intern(blockId, Map.of());
    }

    /**
     * The state reached by setting one property, memoised. Setting the value
     * the state already has returns the state itself.
     */
    public BlockState withProperty(BlockState state, String property, String value) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(property, "property");
        Objects.requireNonNull(value, "value");
        if (value.equals(state.get(property))) {
            return state;
        }
        validate(property, value);
        String key = state.id() + "|" + property + "=" + value;
        BlockState cached = transitions.get(key);
        if (cached != null) {
            return cached;
        }
        Map<String, String> next = new TreeMap<>(state.properties());
        next.put(property, value);
        BlockState result = intern(state.blockId(), next);
        transitions.put(key, result);
        return result;
    }

    /** Derived traits for a state, resolved once and then LRU-cached. */
    public Traits traits(BlockState state) {
        Objects.requireNonNull(state, "state");
        Traits cached = traitCache.get(state.id());
        if (cached != null) {
            traitHits++;
            return cached;
        }
        traitMisses++;
        Traits resolved = Objects.requireNonNull(resolver.resolve(state),
                "resolver returned null for " + state);
        traitCache.put(state.id(), resolved);
        return resolved;
    }

    /** Drop cached traits (e.g. after a config reload changes the resolver's answers). */
    public void clearTraits() {
        traitCache.clear();
    }

    public Stats stats() {
        return new Stats(interned.size(), transitions.size(), traitCache.size(),
                traitHits, traitMisses);
    }

    private void validate(String property, String value) {
        Set<String> allowed = allowedValues.get(property);
        if (allowed != null && !allowed.contains(value)) {
            throw new IllegalArgumentException(
                    "value '" + value + "' not allowed for property '" + property + "': " + allowed);
        }
    }
}
