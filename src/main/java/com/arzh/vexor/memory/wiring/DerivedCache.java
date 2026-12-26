package com.arzh.vexor.memory.wiring;

import com.arzh.vexor.memory.BoundedStore;
import com.arzh.vexor.memory.CacheCounters;
import com.arzh.vexor.memory.HeapAccountant;
import com.arzh.vexor.memory.StateKeyPacker;

import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/**
 * Gate + fail-open wrapper around {@link BoundedStore} for derived data
 * VEXOR computes and can recompute (e.g. baked quad lists per
 * model-id + packed state key). Eviction or a closed gate only costs a
 * recompute; correctness never depends on a hit.
 *
 * <p>Not a section-mesh cache: SectionVault/MemoryLedger already own that
 * job. Do not put section payloads here as well (double accounting, two
 * eviction policies fighting).
 *
 * <p>Fail-open detail: BoundedStore itself propagates weigher exceptions
 * from put/clear. This wrapper catches pool-layer throwables: get returns
 * null (caller recomputes), put returns false (caller keeps its value),
 * clear is best-effort. Repeated failures trip the gate.
 *
 * <p>Accounting honesty: {@link HeapAccountant} totals are exact with
 * respect to the caller's weigher only. If the weigher estimates (e.g. a
 * stated bytes-per-quad figure), the byte total is an estimate too and
 * diagnostics must label it that way.
 */
public final class DerivedCache<K, V> {

    /**
     * Defaults sized for derived model data, smaller than BoundedStore's
     * generic 8192 entries / 64 MiB: 2048 entries / 16 MiB is 1/128 of the
     * same stated 2 GiB heap assumption. Tunable via constructor; not a
     * measured optimum.
     */
    public static final int DEFAULT_MAX_ENTRIES = 2048;
    public static final long DEFAULT_MAX_BYTES = 16L * 1024 * 1024;

    private final MemoryGate gate;
    private final BoundedStore<K, V> store;

    public DerivedCache(MemoryGate gate, ToLongFunction<V> weigher) {
        this(gate, DEFAULT_MAX_ENTRIES, DEFAULT_MAX_BYTES, weigher);
    }

    public DerivedCache(MemoryGate gate, int maxEntries, long maxBytes,
                        ToLongFunction<V> weigher) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.store = new BoundedStore<>(maxEntries, maxBytes, weigher);
    }

    /** Cached value or null (miss, gate closed, or pool failure). */
    public V get(K key) {
        Objects.requireNonNull(key, "key");
        if (!gate.active(MemoryGate.Pool.DERIVED_CACHE)) {
            return null;
        }
        try {
            return store.get(key);
        } catch (Throwable t) {
            gate.recordFailure(MemoryGate.Pool.DERIVED_CACHE, t);
            return null;
        }
    }

    /** Get-or-compute: supplier runs on miss/gate-closed/failure. */
    public V compute(K key, Supplier<V> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        V hit = get(key);
        if (hit != null) {
            return hit;
        }
        V fresh = Objects.requireNonNull(supplier.get(), "supplier returned null");
        put(key, fresh);
        return fresh;
    }

    /** True if stored; false means caller simply keeps its own reference. */
    public boolean put(K key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        if (!gate.active(MemoryGate.Pool.DERIVED_CACHE)) {
            return false;
        }
        try {
            return store.put(key, value);
        } catch (Throwable t) {
            gate.recordFailure(MemoryGate.Pool.DERIVED_CACHE, t);
            return false;
        }
    }

    /**
     * Pack a model's property values into a cache-key long. Returns -1 on
     * any packing failure (out-of-domain value, wrong arity): the caller
     * must then bypass the cache entirely. -1 is never a valid packed key
     * (packer uses at most 63 bits, sign bit always 0), so a failed pack
     * can never collide with a real entry.
     */
    public static long packStateOrBypass(StateKeyPacker packer, int... values) {
        try {
            return packer.packFields(values);
        } catch (Throwable t) {
            return -1L;
        }
    }

    public int size() { return store.size(); }
    public CacheCounters counters() { return store.counters(); }
    public HeapAccountant accountant() { return store.accountant(); }

    /** Required on resource reload: derived data may embed reloaded data. */
    public void clear() {
        try {
            store.clear();
        } catch (Throwable t) {
            gate.recordFailure(MemoryGate.Pool.DERIVED_CACHE, t);
        }
    }
}
