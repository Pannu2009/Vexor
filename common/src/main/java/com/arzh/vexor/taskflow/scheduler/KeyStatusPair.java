package com.arzh.vexor.taskflow.scheduler;

import java.util.Objects;

/**
 * A dependency declaration: the item at {@code key} must be at least at
 * {@code status}.
 */
public final class KeyStatusPair<K, V, Ctx> {

    private final K key;
    private final ItemStatus<K, V, Ctx> status;

    public KeyStatusPair(K key, ItemStatus<K, V, Ctx> status) {
        this.key = Objects.requireNonNull(key, "key");
        this.status = Objects.requireNonNull(status, "status");
    }

    public K key() {
        return this.key;
    }

    public ItemStatus<K, V, Ctx> status() {
        return this.status;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof KeyStatusPair<?, ?, ?> other)) {
            return false;
        }
        return Objects.equals(this.key, other.key) && Objects.equals(this.status, other.status);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.key, this.status);
    }

    @Override
    public String toString() {
        return "(" + this.key + " @ " + this.status + ")";
    }
}
