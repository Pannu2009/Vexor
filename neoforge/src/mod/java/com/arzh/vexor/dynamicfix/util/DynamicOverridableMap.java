package com.arzh.vexor.dynamicfix.util;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Function;

/**
 * A computed map whose entries can be overridden: explicit puts win over the
 * computed values, and null values are rejected.
 */
public class DynamicOverridableMap<K, V> extends DynamicMap<K, V> {

    private final Map<K, V> overrides = new Object2ObjectOpenHashMap<>();

    public DynamicOverridableMap(Class<K> keyClass, Function<K, V> function) {
        super(keyClass, function);
    }

    @Override
    public @Nullable V put(K key, V value) {
        if (value == null) {
            throw new IllegalArgumentException();
        }
        this.overrides.put(key, value);
        return null;
    }

    @Override
    public V get(Object key) {
        V overridden = this.overrides.get(key);
        return overridden != null ? overridden : super.get(key);
    }

    @Override
    public void putAll(@NotNull Map<? extends K, ? extends V> entries) {
        for (V value : entries.values()) {
            if (value == null) {
                throw new IllegalArgumentException();
            }
        }
        this.overrides.putAll(entries);
    }
}
