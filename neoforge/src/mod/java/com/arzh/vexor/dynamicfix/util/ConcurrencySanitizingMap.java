package com.arzh.vexor.dynamicfix.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Delegating map that fails fast when touched from any thread other than
 * its owner, turning silent data races into loud errors.
 */
public class ConcurrencySanitizingMap<K, V> implements Map<K, V> {
    private final Map<K, V> delegate;
    private final Thread owner;

    public ConcurrencySanitizingMap(Map<K, V> map, Thread owner) {
        this.delegate = map;
        this.owner = owner;
    }

    private <R> R onOwnerThread(Supplier<R> action) {
        Thread current = Thread.currentThread();
        if (current != this.owner) {
            throw new IllegalStateException(
                    "Map is being accessed on thread " + current + " while owned by " + this.owner);
        }
        return action.get();
    }

    private void onOwnerThread(Runnable action) {
        this.onOwnerThread(() -> {
            action.run();
            return null;
        });
    }

    @Override
    public int size() {
        return this.onOwnerThread(this.delegate::size);
    }

    @Override
    public boolean isEmpty() {
        return this.onOwnerThread(this.delegate::isEmpty);
    }

    @Override
    public boolean containsKey(Object key) {
        return this.onOwnerThread(() -> this.delegate.containsKey(key));
    }

    @Override
    public boolean containsValue(Object value) {
        return this.onOwnerThread(() -> this.delegate.containsValue(value));
    }

    @Override
    public V get(Object key) {
        return this.onOwnerThread(() -> this.delegate.get(key));
    }

    @Override
    public @Nullable V put(K key, V value) {
        return this.onOwnerThread(() -> this.delegate.put(key, value));
    }

    @Override
    public V remove(Object key) {
        return this.onOwnerThread(() -> this.delegate.remove(key));
    }

    @Override
    public void putAll(@NotNull Map<? extends K, ? extends V> entries) {
        this.onOwnerThread(() -> this.delegate.putAll(entries));
    }

    @Override
    public void clear() {
        this.onOwnerThread(this.delegate::clear);
    }

    @Override
    public @NotNull Set<K> keySet() {
        return this.onOwnerThread(this.delegate::keySet);
    }

    @Override
    public @NotNull Collection<V> values() {
        return this.onOwnerThread(this.delegate::values);
    }

    @Override
    public @NotNull Set<Entry<K, V>> entrySet() {
        return this.onOwnerThread(this.delegate::entrySet);
    }
}
