package com.arzh.vexor.memory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Registry that wires the memory cores ({@link CanonicalPool},
 * {@link BoundedStore}, {@link InternPool}) into one gate, one
 * clear-all, and one diagnostics snapshot, so the host lifecycle hook
 * can toggle or empty every VEXOR pool at the same points (settings
 * apply, world exit) without knowing each pool's type.
 *
 * <p>Subsystems keep owning their pools and register a {@link Managed}
 * view here, usually via the {@code canonical} / {@code bounded} /
 * {@code intern} adapters. Registering does not transfer ownership:
 * this class never puts or gets entries, it only forwards
 * enable/clear and reads counters.
 *
 * <p>Fail-open throughout: a pool whose enable/clear/stats throws is
 * counted and skipped, the remaining pools still get the call, and
 * nothing propagates into the lifecycle caller. Duplicate or blank
 * names are rejected with {@code false}, never an exception. A
 * disabled pool is not cleared by disabling; entries stay until
 * {@link #clearAll()} so toggling a setting does not force a rebuild.
 *
 * <p>Stats honesty: {@code bytes} is the exact tracked weight for a
 * bounded store and {@code -1} (unknown) for pools that do not weigh
 * entries. No estimate is invented for them. {@code refusals} is the
 * intern pool's at-capacity count; {@code evictions} is real eviction
 * from the other two. They are kept separate because they mean
 * different things.
 *
 * <p>Threading: registry calls are synchronized; the pools keep their
 * own threading rules. Note {@link InternPool} is not internally
 * synchronized, so an intern pool registered here must still be used
 * from one thread (or externally locked) by its owner.
 */
public final class MemoryPools {

    /** Uniform view of one pool for gating, clearing, and stats. */
    public interface Managed {
        String name();
        void setEnabled(boolean enabled);
        void clear();
        PoolStats stats();
    }

    /** Per-pool counters. {@code bytes} is -1 when not weighed. */
    public record PoolStats(String name, long entries, long bytes,
                            long hits, long misses, long evictions,
                            long refusals, long failures) { }

    /** Aggregate snapshot; {@code weighedBytes} sums known bytes only. */
    public record Diagnostics(boolean enabled, int pools,
                              long entries, long weighedBytes,
                              long hits, long misses, long evictions,
                              long refusals, long failures,
                              long rejected, long clearCalls,
                              long poolErrors, List<PoolStats> perPool) {
        public Diagnostics {
            perPool = List.copyOf(perPool);
        }
    }

    private final Map<String, Managed> pools = new LinkedHashMap<>();
    private volatile boolean enabled = true;
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong clearCalls = new AtomicLong();
    private final AtomicLong poolErrors = new AtomicLong();

    /** Register a pool view. False (never throws) on a bad/duplicate name. */
    public synchronized boolean register(Managed pool) {
        if (pool == null || pool.name() == null || pool.name().isBlank()
                || pools.containsKey(pool.name())) {
            rejected.incrementAndGet();
            return false;
        }
        pools.put(pool.name(), pool);
        // A pool registered while the gate is off starts off.
        try {
            pool.setEnabled(enabled);
        } catch (Throwable t) {
            poolErrors.incrementAndGet();
        }
        return true;
    }

    /** Master gate, forwarded to every pool; entries are kept. */
    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        for (Managed pool : pools.values()) {
            try {
                pool.setEnabled(enabled);
            } catch (Throwable t) {
                poolErrors.incrementAndGet();
            }
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Empty every pool (world exit). One bad pool stops nothing. */
    public synchronized void clearAll() {
        clearCalls.incrementAndGet();
        for (Managed pool : pools.values()) {
            try {
                pool.clear();
            } catch (Throwable t) {
                poolErrors.incrementAndGet();
            }
        }
    }

    public synchronized Diagnostics diagnostics() {
        List<PoolStats> perPool = new ArrayList<>();
        long entries = 0, weighedBytes = 0, hits = 0, misses = 0;
        long evictions = 0, refusals = 0, failures = 0;
        for (Managed pool : pools.values()) {
            PoolStats stats;
            try {
                stats = pool.stats();
            } catch (Throwable t) {
                poolErrors.incrementAndGet();
                continue;
            }
            if (stats == null) {
                poolErrors.incrementAndGet();
                continue;
            }
            perPool.add(stats);
            entries += Math.max(0, stats.entries());
            if (stats.bytes() >= 0) {
                weighedBytes += stats.bytes();
            }
            hits += stats.hits();
            misses += stats.misses();
            evictions += stats.evictions();
            refusals += stats.refusals();
            failures += stats.failures();
        }
        return new Diagnostics(enabled, pools.size(), entries, weighedBytes,
                hits, misses, evictions, refusals, failures,
                rejected.get(), clearCalls.get(), poolErrors.get(), perPool);
    }

    /** Adapter for a deduplication pool (bytes not weighed: -1). */
    public static <K, V> Managed canonical(String name, CanonicalPool<K, V> pool) {
        return new Managed() {
            @Override public String name() { return name; }
            @Override public void setEnabled(boolean e) { pool.setEnabled(e); }
            @Override public void clear() { pool.clear(); }
            @Override public PoolStats stats() {
                CacheCounters.Snapshot c = pool.counters().snapshot();
                return new PoolStats(name, pool.size(), -1,
                        c.hits(), c.misses(), c.evictions(), 0, c.failures());
            }
        };
    }

    /** Adapter for a bounded store (bytes are its exact tracked weight). */
    public static <K, V> Managed bounded(String name, BoundedStore<K, V> store) {
        return new Managed() {
            @Override public String name() { return name; }
            @Override public void setEnabled(boolean e) { store.setEnabled(e); }
            @Override public void clear() { store.clear(); }
            @Override public PoolStats stats() {
                CacheCounters.Snapshot c = store.counters().snapshot();
                return new PoolStats(name, store.size(),
                        store.accountant().snapshot().bytes(),
                        c.hits(), c.misses(), c.evictions(),
                        c.oversizeRejections(), c.failures());
            }
        };
    }

    /** Adapter for an intern pool (bytes not weighed: -1). */
    public static <K, V> Managed intern(String name, InternPool<K, V> pool) {
        return new Managed() {
            @Override public String name() { return name; }
            @Override public void setEnabled(boolean e) { pool.setEnabled(e); }
            @Override public void clear() { pool.clear(); }
            @Override public PoolStats stats() {
                return new PoolStats(name, pool.size(), -1,
                        pool.hits(), pool.misses(), 0, pool.refusals(), 0);
            }
        };
    }
}
