package com.arzh.vexor.dynamicfix.blockstate;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Append-only stand-in for the state-definition map.
 *
 * <p>Construction of a block's states only ever appends entries in order, so
 * they are kept in two flat pre-sized arrays instead of a hash table. The
 * first keyed lookup materialises a real hash map from those arrays; after
 * that point appending is rejected, because the lookup would go stale.
 * Removal is unsupported. Duplicate keys may be appended; the materialised
 * lookup keeps the last value for a duplicated key.
 */
public class FakeStateMap<S> implements Map<Map<Property<?>, Comparable<?>>, S> {
    private final Map<Property<?>, Comparable<?>>[] propertyKeys;
    private final Object[] stateValues;
    private int count;
    private Map<Map<Property<?>, Comparable<?>>, S> lookup;

    @SuppressWarnings("unchecked")
    public FakeStateMap(int numStates) {
        this.propertyKeys = new Map[numStates];
        this.stateValues = new Object[numStates];
    }

    @Override
    public int size() {
        return count;
    }

    @Override
    public boolean isEmpty() {
        return count == 0;
    }

    @Override
    public boolean containsKey(Object key) {
        return lookup().containsKey(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return lookup().containsValue(value);
    }

    @Override
    public S get(Object key) {
        return lookup().get(key);
    }

    @SuppressWarnings("unchecked")
    private Map<Map<Property<?>, Comparable<?>>, S> lookup() {
        Map<Map<Property<?>, Comparable<?>>, S> built = lookup;
        if (built == null) {
            built = new Object2ObjectOpenHashMap<>(count);
            for (int slot = 0; slot < count; slot++) {
                built.put(propertyKeys[slot], (S) stateValues[slot]);
            }
            lookup = built;
        }
        return built;
    }

    @Nullable
    @Override
    public S put(Map<Property<?>, Comparable<?>> key, S value) {
        if (lookup != null) {
            throw new IllegalStateException("Cannot populate map after fast lookup is built");
        }
        propertyKeys[count] = key;
        stateValues[count] = value;
        count++;
        return null;
    }

    @Override
    public void putAll(@NotNull Map<? extends Map<Property<?>, Comparable<?>>, ? extends S> source) {
        source.forEach(this::put);
    }

    @Override
    public S remove(Object key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void clear() {
        Arrays.fill(propertyKeys, 0, count, null);
        Arrays.fill(stateValues, 0, count, null);
        count = 0;
    }

    @NotNull
    @Override
    public Set<Map<Property<?>, Comparable<?>>> keySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Map<Property<?>, Comparable<?>>> iterator() {
                return Arrays.stream(propertyKeys, 0, count).iterator();
            }

            @Override
            public int size() {
                return count;
            }
        };
    }

    @NotNull
    @Override
    @SuppressWarnings("unchecked")
    public Collection<S> values() {
        // Fixed-size view sized at creation: set() writes through to the backing slot.
        int viewSize = count;
        List<S> view = new AbstractList<>() {
            @Override
            public S get(int index) {
                if (index < 0 || index >= viewSize) {
                    throw new IndexOutOfBoundsException(index);
                }
                return (S) stateValues[index];
            }

            @Override
            public S set(int index, S element) {
                S previous = get(index);
                stateValues[index] = element;
                return previous;
            }

            @Override
            public int size() {
                return viewSize;
            }
        };
        return view;
    }

    @NotNull
    @Override
    public Set<Entry<Map<Property<?>, Comparable<?>>, S>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public int size() {
                return count;
            }

            @NotNull
            @Override
            @SuppressWarnings("unchecked")
            public Iterator<Entry<Map<Property<?>, Comparable<?>>, S>> iterator() {
                return new Iterator<>() {
                    private int slot;

                    @Override
                    public boolean hasNext() {
                        return slot < count;
                    }

                    @Override
                    public Entry<Map<Property<?>, Comparable<?>>, S> next() {
                        if (slot >= count) {
                            throw new IndexOutOfBoundsException();
                        }
                        Entry<Map<Property<?>, Comparable<?>>, S> entry =
                                new AbstractMap.SimpleImmutableEntry<>(
                                        propertyKeys[slot], (S) stateValues[slot]);
                        slot++;
                        return entry;
                    }
                };
            }
        };
    }
}
