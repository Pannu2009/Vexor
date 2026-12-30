package com.arzh.vexor.taskflow.structs;

import com.arzh.vexor.taskflow.util.Assertions;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A small bounded pool of reusable objects. Allocation prefers a cached
 * instance; release returns an instance to the cache if there is room.
 */
public class SimpleObjectPool<T> {

    private final Function<SimpleObjectPool<T>, T> constructor;
    private final Consumer<T> initializer;
    private final Consumer<T> postRelease;
    private final int size;
    private final Deque<T> cached = new ArrayDeque<>();

    public SimpleObjectPool(Function<SimpleObjectPool<T>, T> constructor, Consumer<T> initializer,
                            Consumer<T> postRelease, int size) {
        this.constructor = Objects.requireNonNull(constructor, "constructor");
        this.initializer = Objects.requireNonNull(initializer, "initializer");
        this.postRelease = Objects.requireNonNull(postRelease, "postRelease");
        Assertions.assertTrue(size > 0, "pool size must be positive");
        this.size = size;
    }

    public T alloc() {
        T object;
        synchronized (this.cached) {
            object = this.cached.pollFirst();
        }
        if (object == null) {
            object = Objects.requireNonNull(this.constructor.apply(this), "pool constructor returned null");
        }
        this.initializer.accept(object);
        return object;
    }

    public void release(T object) {
        Objects.requireNonNull(object, "object");
        this.postRelease.accept(object);
        synchronized (this.cached) {
            if (this.cached.size() < this.size) {
                this.cached.offerFirst(object);
            }
        }
    }
}
