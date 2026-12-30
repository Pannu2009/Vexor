package com.arzh.vexor.chronicload;

import java.util.Objects;
import java.util.Optional;

/** Shared result of a (possibly deduplicated) load request. */
public final class LoadHandle<K, V> {
    private final K key;
    private LoadState state = LoadState.QUEUED;
    private V value;
    private Throwable error;

    LoadHandle(K key) { this.key = Objects.requireNonNull(key, "key"); }

    public K key() { return key; }
    public LoadState state() { return state; }
    public boolean isDone() { return state == LoadState.DONE; }

    /** Value only when DONE; empty while queued/running/failed/cancelled. */
    public Optional<V> value() {
        return state == LoadState.DONE ? Optional.ofNullable(value) : Optional.empty();
    }

    public Optional<Throwable> error() { return Optional.ofNullable(error); }

    void markRunning() { state = LoadState.RUNNING; }
    void markDone(V v) { value = v; state = LoadState.DONE; }
    void markFailed(Throwable t) { error = t; state = LoadState.FAILED; }
    void markCancelled() { state = LoadState.CANCELLED; }
}
