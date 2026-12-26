package com.arzh.vexor.memory.wiring;

import com.arzh.vexor.memory.CanonicalPool;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Gate + fail-open wrapper around {@link CanonicalPool} for identical
 * immutable payloads VEXOR itself creates (e.g. repeated quad-template
 * arrays, shader-source strings, baked model quad lists keyed by a
 * caller-supplied content key).
 *
 * <p>Contract the caller must keep: the returned instance is SHARED.
 * Never mutate it. Only canonicalise values that are immutable by
 * construction or treated as read-only by every consumer. Mutable or
 * identity-sensitive objects (anything vanilla hands out, item stacks,
 * live block entities) must never go through here — and no event/API hook
 * could safely substitute them anyway.
 *
 * <p>Fail-open detail: CanonicalPool rethrows supplier exceptions and
 * counts them as failures, which conflates caller bugs with pool bugs.
 * This wrapper captures the supplier result in a holder first, so a
 * pool-layer failure after the supplier ran still returns that fresh
 * instance uncached instead of re-running or losing it. A supplier that
 * itself throws propagates to the caller (that is the caller's bug, and
 * hiding it would change behaviour), but does not trip the gate.
 */
public final class PayloadCanonicalizer<K, V> {

    private final MemoryGate gate;
    private final CanonicalPool<K, V> pool;

    public PayloadCanonicalizer(MemoryGate gate) {
        this(gate, CanonicalPool.DEFAULT_CAPACITY);
    }

    public PayloadCanonicalizer(MemoryGate gate, int capacity) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.pool = new CanonicalPool<>(capacity);
    }

    public V canonical(K key, Supplier<V> supplier) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(supplier, "supplier");
        if (!gate.active(MemoryGate.Pool.PAYLOAD)) {
            return require(supplier);
        }
        AtomicReference<V> fresh = new AtomicReference<>();
        AtomicReference<Throwable> supplierError = new AtomicReference<>();
        try {
            return pool.canonical(key, () -> {
                try {
                    V v = require(supplier);
                    fresh.set(v);
                    return v;
                } catch (Throwable t) {
                    supplierError.set(t);
                    throw t instanceof RuntimeException re ? re
                            : new IllegalStateException("supplier failed", t);
                }
            });
        } catch (Throwable t) {
            if (supplierError.get() != null) {
                // Caller's supplier failed: propagate, do not trip the gate.
                if (t instanceof RuntimeException re) throw re;
                throw new IllegalStateException("supplier failed", t);
            }
            gate.recordFailure(MemoryGate.Pool.PAYLOAD, t);
            V v = fresh.get();
            return v != null ? v : require(supplier);
        }
    }

    private V require(Supplier<V> supplier) {
        return Objects.requireNonNull(supplier.get(), "supplier returned null");
    }

    public int size() { return pool.size(); }
    public com.arzh.vexor.memory.CacheCounters counters() { return pool.counters(); }

    /** Required on resource reload: payloads may embed reloaded data. */
    public void clear() { pool.clear(); }
}
