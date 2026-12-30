package com.arzh.vexor.memoryfix.fastmap.table;

import com.arzh.vexor.memoryfix.ducks.FastMapStateHolder;
import com.arzh.vexor.memoryfix.fastmap.FastMap;
import com.google.common.collect.Tables;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class FastmapNeighborTable<S> extends NeighborTableBase<S> {
    private final FastMapStateHolder<S> owner;

    public FastmapNeighborTable(FastMapStateHolder<S> owner) {
        this.owner = owner;
    }

    private FastMap<S> map() {
        return owner.getStateMap();
    }

    private int index() {
        return owner.getStateIndex();
    }

    private List<Property<?>> properties() {
        List<Property<?>> result = new ArrayList<>(map().numProperties());
        for (int i = 0; i < map().numProperties(); i++) {
            result.add(map().getKey(i).getProperty());
        }
        return result;
    }

    private List<Comparable<?>> alternativeValues(Property<?> prop) {
        Comparable<?> current = map().getValue(index(), prop);
        List<Comparable<?>> result = new ArrayList<>();
        for (Comparable<?> value : prop.getPossibleValues()) {
            if (!value.equals(current)) {
                result.add(value);
            }
        }
        return result;
    }

    @Override
    public boolean contains(@Nullable Object rowKey, @Nullable Object columnKey) {
        if (!(rowKey instanceof Property<?> prop) || !(columnKey instanceof Comparable<?>)) {
            return false;
        }
        Comparable<?> current = map().getValue(index(), prop);
        return current != null && !current.equals(columnKey)
                && prop.getPossibleValues().contains(columnKey);
    }

    @Override
    public boolean containsRow(@Nullable Object rowKey) {
        return rowKey instanceof Property<?> prop && map().getValue(index(), prop) != null;
    }

    @Override
    public boolean containsColumn(@Nullable Object columnKey) {
        for (Property<?> prop : properties()) {
            if (alternativeValues(prop).contains(columnKey)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean containsValue(@Nullable Object value) {
        if (value == null) {
            return false;
        }
        for (Property<?> prop : properties()) {
            for (Comparable<?> alternative : alternativeValues(prop)) {
                if (value.equals(map().with(index(), prop, alternative))) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    @Nullable
    public S get(@Nullable Object rowKey, @Nullable Object columnKey) {
        if (!(rowKey instanceof Property<?> prop) || !(columnKey instanceof Comparable<?> value)) {
            return null;
        }
        return map().with(index(), prop, value);
    }

    @Override
    public boolean isEmpty() {
        return map().isSingleState();
    }

    @Override
    public int size() {
        int total = 0;
        for (int i = 0; i < map().numProperties(); i++) {
            total += map().getKey(i).numValues();
        }
        return total;
    }

    @Override
    public Map<Comparable<?>, S> row(@NotNull Property<?> rowKey) {
        Map<Comparable<?>, S> result = new HashMap<>();
        for (Comparable<?> value : alternativeValues(rowKey)) {
            result.put(value, map().with(index(), rowKey, value));
        }
        return result;
    }

    @Override
    public Map<Property<?>, S> column(@NotNull Comparable<?> columnKey) {
        Map<Property<?>, S> result = new HashMap<>();
        for (Property<?> prop : properties()) {
            if (alternativeValues(prop).contains(columnKey)) {
                result.put(prop, map().with(index(), prop, columnKey));
            }
        }
        return result;
    }

    @Override
    public Set<Cell<Property<?>, Comparable<?>, S>> cellSet() {
        Set<Cell<Property<?>, Comparable<?>, S>> result = new HashSet<>();
        for (Property<?> prop : properties()) {
            for (Comparable<?> value : alternativeValues(prop)) {
                result.add(Tables.immutableCell(prop, value, map().with(index(), prop, value)));
            }
        }
        return result;
    }

    @Override
    public Set<Property<?>> rowKeySet() {
        return owner.getVanillaPropertyMap().keySet();
    }

    @Override
    public Set<Comparable<?>> columnKeySet() {
        Set<Comparable<?>> result = new HashSet<>();
        for (Property<?> prop : properties()) {
            result.addAll(alternativeValues(prop));
        }
        return result;
    }

    @Override
    public Collection<S> values() {
        Set<S> result = new HashSet<>();
        for (Cell<Property<?>, Comparable<?>, S> cell : cellSet()) {
            result.add(cell.getValue());
        }
        return result;
    }

    @Override
    public Map<Property<?>, Map<Comparable<?>, S>> rowMap() {
        Map<Property<?>, Map<Comparable<?>, S>> result = new HashMap<>();
        for (Property<?> prop : properties()) {
            result.put(prop, row(prop));
        }
        return result;
    }

    @Override
    public Map<Comparable<?>, Map<Property<?>, S>> columnMap() {
        Map<Comparable<?>, Map<Property<?>, S>> result = new HashMap<>();
        for (Map.Entry<Property<?>, Map<Comparable<?>, S>> row : rowMap().entrySet()) {
            for (Map.Entry<Comparable<?>, S> cell : row.getValue().entrySet()) {
                result.computeIfAbsent(cell.getKey(), k -> new HashMap<>())
                        .put(row.getKey(), cell.getValue());
            }
        }
        return result;
    }
}
