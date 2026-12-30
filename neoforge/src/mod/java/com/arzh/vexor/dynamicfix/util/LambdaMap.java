package com.arzh.vexor.dynamicfix.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Read-only map facade whose values are computed on demand: every key is
 * present, iteration is empty, and mutation is rejected (clearing is a no-op).
 */
public class LambdaMap<K, V> implements Map<K, V> {
    private final Function<K, V> valueFunction;

    public LambdaMap(Function<K, V> supplier) {
        this.valueFunction = supplier;
    }

    @Override
    public int size() {
        return 1;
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

    @Override
    @SuppressWarnings("unchecked")
    public V get(Object key) {
        return this.valueFunction.apply((K) key);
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
