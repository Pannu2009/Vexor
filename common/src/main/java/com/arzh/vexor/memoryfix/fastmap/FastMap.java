package com.arzh.vexor.memoryfix.fastmap;

import it.unimi.dsi.fastutil.objects.ReferenceArraySet;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class FastMap<Value> {
    private final FastMapKey<?>[] keys;
    private final Value[] statesByIndex;
    private final Map<Property<?>, Integer> positionByProperty = new IdentityHashMap<>();
    private final ReferenceSet<Property<?>> propertySet;

    @SuppressWarnings("unchecked")
    public FastMap(Collection<Property<?>> properties,
                   Map<Map<Property<?>, Comparable<?>>, Value> valuesMap,
                   boolean compact) {
        List<FastMapKey<?>> built = new ArrayList<>(properties.size());
        int factor = 1;
        for (Property<?> prop : properties) {
            positionByProperty.put(prop, built.size());
            FastMapKey<?> key = compact
                    ? new CompactFastMapKey<>(prop, factor)
                    : new BinaryFastMapKey<>(prop, factor);
            built.add(key);
            factor *= key.getFactorToNext();
        }
        this.keys = built.toArray(new FastMapKey<?>[0]);
        this.statesByIndex = (Value[]) new Object[factor];
        for (Map.Entry<Map<Property<?>, Comparable<?>>, Value> entry : valuesMap.entrySet()) {
            statesByIndex[getIndexOf(entry.getKey())] = entry.getValue();
        }
        this.propertySet = properties.size() < 5
                ? new ReferenceArraySet<>(properties)
                : new ReferenceLinkedOpenHashSet<>(properties);
    }

    @Nullable
    public Value with(int oldIndex, Property<?> prop, Object value) {
        if (!(value instanceof Comparable<?> comparable)) {
            return null;
        }
        FastMapKey<?> key = keyFor(prop);
        if (key == null) {
            return null;
        }
        int newIndex = key.replaceIn(oldIndex, comparable);
        return newIndex < 0 ? null : statesByIndex[newIndex];
    }

    public int getIndexOf(Map<Property<?>, Comparable<?>> state) {
        int index = 0;
        for (FastMapKey<?> key : keys) {
            index += key.toPartialMapIndex(state.get(key.getProperty()));
        }
        return index;
    }

    @Nullable
    public <T extends Comparable<T>> T getValue(int stateIndex, Property<T> property) {
        FastMapKey<T> key = keyFor(property);
        return key == null ? null : key.getValue(stateIndex);
    }

    @Nullable
    public Comparable<?> getValue(int stateIndex, Object key) {
        return key instanceof Property<?> prop ? getValue(stateIndex, prop) : null;
    }

    public Map.Entry<Property<?>, Comparable<?>> getEntry(int propertyIndex, int stateIndex) {
        FastMapKey<?> key = keys[propertyIndex];
        return new AbstractMap.SimpleImmutableEntry<>(key.getProperty(), key.getValue(stateIndex));
    }

    public int numProperties() {
        return keys.length;
    }

    public FastMapKey<?> getKey(int keyIndex) {
        return keys[keyIndex];
    }

    public boolean isSingleState() {
        return statesByIndex.length == 1;
    }

    public ReferenceSet<Property<?>> getPropertySet() {
        return propertySet;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private <T extends Comparable<T>> FastMapKey<T> keyFor(Property<T> prop) {
        Integer position = positionByProperty.get(prop);
        return position == null ? null : (FastMapKey<T>) keys[position];
    }
}
