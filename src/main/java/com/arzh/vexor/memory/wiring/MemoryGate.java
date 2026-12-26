package com.arzh.vexor.memory.wiring;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Gates for the memory pools: one master switch, one switch per pool, and
 * a per-pool failure trip. A tripped or disabled pool is bypassed by its
 * wrapper (fail-open: the caller keeps its own instance / uncached value),
 * so gating can never change gameplay output, only allocation.
 *
 * <p>Defaults: master and every pool on. That is a proposal, not a measured
 * result: the pools are bounded and hold only VEXOR-owned immutable values,
 * but no in-game memory saving has been measured yet (see lane4 report).
 * Presets must never flip these switches; they are user/config state only,
 * same rule HostConfig applies to gameplay throttles.
 */
public final class MemoryGate {

    public enum Pool { PAINT, CELL, PAYLOAD, DERIVED_CACHE }

    /** Consecutive pool-layer failures before that pool trips off. */
    public static final int DEFAULT_FAILURE_LIMIT = 3;

    private final AtomicBoolean master = new AtomicBoolean(true);
    private final Map<Pool, AtomicBoolean> enabled = new EnumMap<>(Pool.class);
    private final Map<Pool, AtomicBoolean> tripped = new EnumMap<>(Pool.class);
    private final Map<Pool, AtomicInteger> failures = new EnumMap<>(Pool.class);
    private final int failureLimit;
    private final Consumer<String> logSink;

    public MemoryGate(Consumer<String> logSink) {
        this(DEFAULT_FAILURE_LIMIT, logSink);
    }

    public MemoryGate(int failureLimit, Consumer<String> logSink) {
        this.failureLimit = Math.max(1, failureLimit);
        this.logSink = logSink != null ? logSink : s -> { };
        for (Pool p : Pool.values()) {
            enabled.put(p, new AtomicBoolean(true));
            tripped.put(p, new AtomicBoolean(false));
            failures.put(p, new AtomicInteger());
        }
    }

    public boolean active(Pool pool) {
        return master.get() && enabled.get(pool).get() && !tripped.get(pool).get();
    }

    public boolean masterEnabled() { return master.get(); }
    public boolean poolEnabled(Pool pool) { return enabled.get(pool).get(); }
    public boolean tripped(Pool pool) { return tripped.get(pool).get(); }
    public int failureCount(Pool pool) { return failures.get(pool).get(); }

    public void setMasterEnabled(boolean on) { master.set(on); }
    public void setPoolEnabled(Pool pool, boolean on) { enabled.get(pool).set(on); }

    /** Record a pool-layer failure; trips (and logs once) at the limit. */
    public void recordFailure(Pool pool, Throwable cause) {
        if (failures.get(pool).incrementAndGet() >= failureLimit
                && tripped.get(pool).compareAndSet(false, true)) {
            logSink.accept("VEXOR memory pool disabled after repeated failures: "
                    + pool + " (" + cause + "); callers keep uncached values");
        }
    }

    /** Clear trips/failure counts (e.g. after a resource reload). */
    public void resetTrips() {
        for (Pool p : Pool.values()) {
            failures.get(p).set(0);
            tripped.get(p).set(false);
        }
    }
}
