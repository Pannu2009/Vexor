package com.arzh.vexor.dynamicfix.util;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Item-to-model-location view that computes locations on lookup instead of
 * holding one per item. It reports the item registry's size and claims every
 * key, but iteration views and mutation are unsupported.
 */
public class ItemMesherMap<K> implements Map<K, ModelResourceLocation> {
    private final Function<K, ModelResourceLocation> locationLookup;

    public ItemMesherMap(Function<K, ModelResourceLocation> getLocation) {
        this.locationLookup = getLocation;
    }

    @Override
    @SuppressWarnings("unchecked")
    public ModelResourceLocation get(Object key) {
        return this.locationLookup.apply((K) key);
    }

    @Override
    public int size() {
        return BuiltInRegistries.ITEM.keySet().size();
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
        return false;
    }

    @Nullable
    @Override
    public ModelResourceLocation put(K key, ModelResourceLocation value) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ModelResourceLocation remove(Object key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void putAll(@NotNull Map<? extends K, ? extends ModelResourceLocation> entries) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void clear() {
        throw new UnsupportedOperationException();
    }

    @NotNull
    @Override
    public Set<K> keySet() {
        throw new UnsupportedOperationException();
    }

    @NotNull
    @Override
    public Collection<ModelResourceLocation> values() {
        throw new UnsupportedOperationException();
    }

    @NotNull
    @Override
    public Set<Map.Entry<K, ModelResourceLocation>> entrySet() {
        throw new UnsupportedOperationException();
    }
}
