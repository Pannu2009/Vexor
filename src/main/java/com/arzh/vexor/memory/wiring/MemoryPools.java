package com.arzh.vexor.memory.wiring;

import com.arzh.vexor.memory.CacheCounters;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;

/**
 * Facade owning every memory pool plus its lifecycle. The platform layer
 * (NeoForge entrypoint) constructs one instance, hands the typed wrappers
 * to VEXOR call sites, and forwards lifecycle signals here:
 *
 * <ul>
 *   <li>resource reload  -&gt; {@link #onResourceReload()}</li>
 *   <li>world unload / logout -&gt; {@link #onWorldUnload()}</li>
 *   <li>settings applied -&gt; {@link #applySettings(boolean, boolean, boolean, boolean, boolean)}</li>
 *   <li>periodic (throttled) -&gt; {@link #diagnostics(long)} for overlay/log</li>
 * </ul>
 *
 * <p>Clearing matrix (why): paint values are pure and survive reload;
 * cell stateIds and any payload/derived data may embed registry or
 * resource data whose meaning changes on reload, so they clear. World
 * unload clears cell + derived data (world-specific) but keeps payload
 * canonicals that are resource-derived, not world-derived — if a payload
 * ever embeds world data, clear it there too and update this note.
 *
 * <p>Every method is fail-open: lifecycle and settings calls never throw
 * into the platform layer.
 */
public final class MemoryPools<K, V> {

    private final MemoryGate gate;
    private final PaintInterner paints;
    private final CellInterner cells;
    private final PayloadCanonicalizer<K, V> payloads;
    private final DerivedCache<K, V> derived;
    private final Consumer<String> logSink;

    public MemoryPools(Consumer<String> logSink, ToLongFunction<V> derivedWeigher) {
        this.logSink = logSink != null ? logSink : s -> { };
        this.gate = new MemoryGate(this.logSink);
        this.paints = new PaintInterner(gate);
        this.cells = new CellInterner(gate);
        this.payloads = new PayloadCanonicalizer<>(gate);
        this.derived = new DerivedCache<>(gate, derivedWeigher);
    }

    public MemoryGate gate() { return gate; }
    public PaintInterner paints() { return paints; }
    public CellInterner cells() { return cells; }
    public PayloadCanonicalizer<K, V> payloads() { return payloads; }
    public DerivedCache<K, V> derived() { return derived; }

    /** Resource/datapack reload: clear meaning-sensitive pools, re-arm trips. */
    public void onResourceReload() {
        runQuietly("reload", () -> {
            cells.clear();
            payloads.clear();
            derived.clear();
            gate.resetTrips();
        });
    }

    /** World unload / logout: drop world-specific entries. */
    public void onWorldUnload() {
        runQuietly("world-unload", () -> {
            cells.clear();
            derived.clear();
        });
    }

    /**
     * Apply user settings. Disabling a pool also clears it, so turning a
     * pool off actually frees its memory instead of just bypassing it
     * (BoundedStore.setEnabled(false) alone would retain entries).
     */
    public void applySettings(boolean master, boolean paint, boolean cell,
                              boolean payload, boolean derivedCache) {
        runQuietly("apply-settings", () -> {
            gate.setMasterEnabled(master);
            applyPool(MemoryGate.Pool.PAINT, paint, paints::clear);
            applyPool(MemoryGate.Pool.CELL, cell, cells::clear);
            applyPool(MemoryGate.Pool.PAYLOAD, payload, payloads::clear);
            applyPool(MemoryGate.Pool.DERIVED_CACHE, derivedCache, derived::clear);
            if (!master) {
                paints.clear(); cells.clear(); payloads.clear(); derived.clear();
            }
        });
    }

    private void applyPool(MemoryGate.Pool pool, boolean on, Runnable clear) {
        boolean was = gate.poolEnabled(pool);
        gate.setPoolEnabled(pool, on);
        if (was && !on) {
            clear.run();
        }
    }

    /**
     * Snapshot for overlay/log. {@code bytesPerInternedInstance} is the
     * caller's unit-size estimate for the labelled estimate field; pass 0
     * to report no estimate.
     */
    public MemoryDiagnostics diagnostics(long bytesPerInternedInstance) {
        CacheCounters.Snapshot p = payloads.counters().snapshot();
        CacheCounters.Snapshot d = derived.counters().snapshot();
        long internHits = paints.hits() + cells.hits();
        return new MemoryDiagnostics(
                gate.masterEnabled(),
                new MemoryDiagnostics.PoolLine("paint",
                        gate.active(MemoryGate.Pool.PAINT), gate.tripped(MemoryGate.Pool.PAINT),
                        paints.size(), paints.hits(), paints.misses(),
                        paints.refusals(), gate.failureCount(MemoryGate.Pool.PAINT)),
                new MemoryDiagnostics.PoolLine("cell",
                        gate.active(MemoryGate.Pool.CELL), gate.tripped(MemoryGate.Pool.CELL),
                        cells.size(), cells.hits(), cells.misses(),
                        cells.refusals(), gate.failureCount(MemoryGate.Pool.CELL)),
                new MemoryDiagnostics.PoolLine("payload",
                        gate.active(MemoryGate.Pool.PAYLOAD), gate.tripped(MemoryGate.Pool.PAYLOAD),
                        payloads.size(), p.hits(), p.misses(),
                        p.evictions(), p.failures()),
                new MemoryDiagnostics.PoolLine("derived",
                        gate.active(MemoryGate.Pool.DERIVED_CACHE), gate.tripped(MemoryGate.Pool.DERIVED_CACHE),
                        derived.size(), d.hits(), d.misses(),
                        d.evictions(), d.failures()),
                derived.accountant().snapshot().bytes(),
                Math.max(0, bytesPerInternedInstance) * internHits);
    }

    private void runQuietly(String stage, Runnable work) {
        try {
            work.run();
        } catch (Throwable t) {
            logSink.accept("VEXOR memory pools " + stage + " failed (ignored): " + t);
        }
    }

    public static <K, V> MemoryPools<K, V> create(
            Consumer<String> logSink, ToLongFunction<V> derivedWeigher) {
        Objects.requireNonNull(derivedWeigher, "derivedWeigher");
        return new MemoryPools<>(logSink, derivedWeigher);
    }
}
