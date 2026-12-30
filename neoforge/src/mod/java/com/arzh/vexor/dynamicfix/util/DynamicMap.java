package com.arzh.vexor.dynamicfix.util;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A map that stores nothing: every lookup computes its value from the key.
 * It claims to contain everything yet reports size zero and empty views,
 * which is exactly what callers replacing an eager cache with on-demand
 * computation need. Keys of the wrong type look up as absent. Mutation is
 * unsupported; subclasses may layer overrides on top.
 */
public class DynamicMap<K, V> implements Map<K, V> {
    protected final Function<K, V> function;

    private final Class<K> keyType;

    public DynamicMap(Class<K> keyClass, Function<K, V> function) {
        this.keyType = keyClass;
        this.function = function;
    }

    @Override
    public V get(Object key) {
        return this.keyType.isInstance(key) ? this.function.apply(this.keyType.cast(key)) : null;
    }

    @Override
    public int size() {
        return 0;
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public boolean containsKey(Object key) {
        return true;
    }

    @Override
    public boolean containsValue(Object value) {
        return true;
    }

    @Nullable
    @Override
    public V put(K key, V value) {
        throw new UnsupportedOperationException();
    }

    @Override
    public V remove(Object key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void putAll(@NotNull Map<? extends K, ? extends V> entries) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void clear() {
        throw new UnsupportedOperationException();
    }

    @NotNull
    @Override
    public Set<K> keySet() {
        return Collections.emptySet();
    }

    @NotNull
    @Override
    public Collection<V> values() {
        return Collections.emptyList();
    }

    @NotNull
    @Override
    public Set<Entry<K, V>> entrySet() {
        return Collections.emptySet();
    }
}
