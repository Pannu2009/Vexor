package com.arzh.vexor.memory.wiring;

import com.arzh.vexor.client.render.model.SurfacePaint;
import com.arzh.vexor.memory.InternPool;

import java.util.Objects;

/**
 * Interns {@link SurfacePaint} values by their packed long form, so the
 * many equal paints a mesher creates share one instance.
 *
 * <p>Safe hook: VEXOR's own model/mesher API only. Call this where a paint
 * is attached to a quad VEXOR builds (QuadDraft.withPaint call sites,
 * BlockMesher quad emission). It cannot and must not touch vanilla model
 * objects: no event exposes their internals for reference replacement.
 *
 * <p>Threading: {@link InternPool} is NOT thread-safe (plain HashMap,
 * non-volatile enabled flag), and baking runs on worker threads, so every
 * access here is synchronized on this wrapper. Contention is bounded by
 * the tiny critical section (one map lookup); measure before optimising.
 *
 * <p>Fail-open: gate off, pool full, or any pool-layer throwable returns
 * the caller's own paint unchanged.
 */
public final class PaintInterner {

    /**
     * Cap rationale: the packed domain is large (kind x shade x emissive x
     * tint slot x alpha step) but real models use a handful of paints;
     * 4096 entries bounds bookkeeping near a few hundred KB worst case and
     * refusals past the cap are fail-open, never eviction of live identity.
     */
    public static final int DEFAULT_CAPACITY = 4096;

    private final MemoryGate gate;
    private final InternPool<Long, SurfacePaint> pool;

    public PaintInterner(MemoryGate gate) {
        this(gate, DEFAULT_CAPACITY);
    }

    public PaintInterner(MemoryGate gate, int capacity) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.pool = new InternPool<>(capacity);
    }

    public SurfacePaint intern(SurfacePaint paint) {
        Objects.requireNonNull(paint, "paint");
        if (!gate.active(MemoryGate.Pool.PAINT)) {
            return paint;
        }
        try {
            synchronized (this) {
                return pool.intern(paint.pack(), () -> paint);
            }
        } catch (Throwable t) {
            gate.recordFailure(MemoryGate.Pool.PAINT, t);
            return paint;
        }
    }

    public synchronized int size() { return pool.size(); }
    public synchronized long hits() { return pool.hits(); }
    public synchronized long misses() { return pool.misses(); }
    public synchronized long refusals() { return pool.refusals(); }

    /** Paints are pure values; clearing is only needed to free memory. */
    public synchronized void clear() { pool.clear(); }
}
