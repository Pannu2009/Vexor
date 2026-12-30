package com.arzh.vexor.memoryfix.impl;

import com.arzh.vexor.memoryfix.ducks.FastMapStateHolder;
import com.arzh.vexor.memoryfix.fastmap.FastMap;
import it.unimi.dsi.fastutil.objects.AbstractReference2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectList;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

public class FastMapEntryMap implements Reference2ObjectMap<Property<?>, Comparable<?>> {
    private final FastMapStateHolder<?> viewedState;

    public FastMapEntryMap(FastMapStateHolder<?> viewedState) {
        this.viewedState = viewedState;
    }

    private FastMap<?> fastMap() {
        return viewedState.getStateMap();
    }

    @Override
    public int size() {
        return fastMap().numProperties();
    }

    @Override
    public boolean isEmpty() {
        return size() == 0;
    }

    @Override
    public boolean containsKey(Object key) {
        return get(key) != null;
    }

    @Override
    public boolean containsValue(Object value) {
        for (Property<?> key : keySet()) {
            if (Objects.equals(value, get(key))) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Nullable
    public Comparable<?> get(@Nullable Object key) {
        return fastMap().getValue(viewedState.getStateIndex(), key);
    }

    @Override
    @NotNull
    public ReferenceSet<Property<?>> keySet() {
        return fastMap().getPropertySet();
    }

    @Override
    @NotNull
    public ObjectCollection<Comparable<?>> values() {
        ObjectList<Comparable<?>> result = new ObjectArrayList<>(size());
        for (Property<?> key : keySet()) {
            result.add(get(key));
        }
        return result;
    }

    @Override
    public void putAll(@NotNull Map<? extends Property<?>, ? extends Comparable<?>> map) {
        throw readOnly();
    }

    @Override
    public void defaultReturnValue(Comparable<?> comparable) {
        throw readOnly();
    }

    @Override
    @Nullable
    public Comparable<?> defaultReturnValue() {
        return null;
    }

    @Override
    public ObjectSet<Entry<Property<?>, Comparable<?>>> reference2ObjectEntrySet() {
        ObjectSet<Entry<Property<?>, Comparable<?>>> result = new ObjectArraySet<>(size());
        for (Property<?> key : keySet()) {
            result.add(new AbstractReference2ObjectMap.BasicEntry<>(key, get(key)));
        }
        return result;
    }

    private static UnsupportedOperationException readOnly() {
        return new UnsupportedOperationException();
    }
}
