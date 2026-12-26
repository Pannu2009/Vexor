package com.arzh.vexor.logic;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Bounded object pool. Reset hook runs exactly once per release;
 * double-release and foreign objects are rejected. Beyond the bound,
 * released objects are dropped for GC rather than retained.
 */
public final class ObjectPool<T> {
    private final Supplier<T> factory;
    private final Consumer<T> reset;
    private final int maxRetained;
    private final ArrayDeque<T> free = new ArrayDeque<>();
    private final IdentityHashMap<T, Boolean> checkedOut = new IdentityHashMap<>();
    private long created;
    private long reused;

    public ObjectPool(Supplier<T> factory, Consumer<T> reset, int maxRetained) {
        this.factory = Objects.requireNonNull(factory, "factory");
        this.reset = Objects.requireNonNull(reset, "reset");
        if (maxRetained < 0) throw new IllegalArgumentException("maxRetained must be >= 0");
        this.maxRetained = maxRetained;
    }

    public T borrow() {
        T value = free.pollFirst();
        if (value == null) {
            value = Objects.requireNonNull(factory.get(), "factory returned null");
            created++;
        } else {
            reused++;
        }
        checkedOut.put(value, Boolean.TRUE);
        return value;
    }

    public void release(T value) {
        Objects.requireNonNull(value, "value");
        if (checkedOut.remove(value) == null) {
            throw new IllegalStateException("double release or foreign object");
        }
        reset.accept(value);
        if (free.size() < maxRetained) free.offerFirst(value);
    }

    public long createdCount() { return created; }
    public long reusedCount() { return reused; }
    public int retainedCount() { return free.size(); }
}
