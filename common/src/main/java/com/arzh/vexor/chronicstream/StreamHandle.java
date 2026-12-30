package com.arzh.vexor.chronicstream;

import java.util.Objects;
import java.util.Optional;

/**
 * Lazy handle for one streamed resource. Callers hold the handle, not the
 * buffer: {@link #value()} is present only while READY, and a placeholder
 * covers QUEUED/LOADING/EVICTED so rendering never blocks on IO.
 */
public final class StreamHandle<K, V> {
    private final K key;
    private StreamState state = StreamState.UNLOADED;
    private DemandPriority priority = DemandPriority.NORMAL;
    private long generation;
    private long sequence;
    private long lastAccess;
    private int refCount;
    private V value;
    private long residentBytes;
    private Throwable error;

    StreamHandle(K key) { this.key = Objects.requireNonNull(key, "key"); }

    public K key() { return key; }
    public StreamState state() { return state; }
    public DemandPriority priority() { return priority; }
    public long generation() { return generation; }
    public int refCount() { return refCount; }
    public long residentBytes() { return state == StreamState.READY ? residentBytes : 0L; }
    public Optional<Throwable> error() { return Optional.ofNullable(error); }
    public boolean isReady() { return state == StreamState.READY; }

    public Optional<V> value() {
        return state == StreamState.READY ? Optional.ofNullable(value) : Optional.empty();
    }

    /** Ready value, else the caller's placeholder/fallback. Never blocks. */
    public V valueOr(V placeholder) {
        return state == StreamState.READY && value != null ? value : placeholder;
    }

    // Package-private mutation, driven only by ChronicStream.
    void queue(DemandPriority p, long gen, long seq) {
        state = StreamState.QUEUED; priority = p; generation = gen; sequence = seq;
        error = null;
    }
    void upgrade(DemandPriority p, long gen) {
        if (p.rank() > priority.rank()) priority = p;
        if (gen > generation) generation = gen;
    }
    void markLoading() { state = StreamState.LOADING; }
    void markReady(V v, long bytes, long access) {
        value = v; residentBytes = Math.max(0L, bytes); lastAccess = access;
        state = StreamState.READY; error = null;
    }
    void markFailed(Throwable t) { error = t; value = null; residentBytes = 0; state = StreamState.FAILED; }
    void markCancelled() { state = StreamState.CANCELLED; }
    /** Drop the buffer reference; returns bytes freed. Caller runs releaser. */
    V detachBuffer() {
        V v = value; value = null; residentBytes = 0; state = StreamState.EVICTED;
        return v;
    }
    void touch(long access) { lastAccess = access; }
    void incRef() { refCount++; }
    boolean decRef() { if (refCount > 0) refCount--; return refCount == 0; }
    long sequence() { return sequence; }
    long lastAccess() { return lastAccess; }
    long rawBytes() { return residentBytes; }
}
