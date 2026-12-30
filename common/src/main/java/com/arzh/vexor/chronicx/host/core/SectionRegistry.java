package com.arzh.vexor.chronicx.host.core;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Main-thread-owned registry of section lifecycle state and generations
 * (spec sections 3.1-3.3). Workers never touch this class: they receive a
 * snapshot plus the generation captured here, and their result is accepted
 * only if that generation is still current when they finish, so a stale
 * mesh can never overwrite newer data.
 *
 * <p>Not thread-safe by design; every method is render/main-thread only.
 * GPU buffer ownership lives in the GPU lane; this class only decides
 * <em>whether</em> a section may be drawn or must be re-meshed.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 3, 7.1.
 * Clean-room: spec + general concurrent-programming knowledge only.
 */
public final class SectionRegistry {

    private static final class Entry {
        SectionState state = SectionState.PENDING;
        long generation;
        boolean everMeshed;
    }

    private final Map<SectionKey, Entry> entries = new HashMap<>();
    private long nextGeneration = 1L;

    /** Absent -&gt; Pending. Re-entering a known section is a no-op. */
    public boolean enter(SectionKey key) {
        Objects.requireNonNull(key);
        if (entries.containsKey(key)) {
            return false;
        }
        Entry e = new Entry();
        e.generation = nextGeneration++;
        entries.put(key, e);
        return true;
    }

    /**
     * Source data changed. Ready/Empty become Stale/Pending so the old mesh
     * keeps drawing (no hole on a single block edit, spec 3.1) while a
     * re-mesh is queued. Returns the new generation, or -1 if absent
     * (invalidating an untracked section must not resurrect it).
     */
    public long invalidate(SectionKey key) {
        Entry e = entries.get(key);
        if (e == null) {
            return -1L;
        }
        e.generation = nextGeneration++;
        e.state = e.everMeshed && e.state.hasDrawableMesh()
                ? SectionState.STALE
                : SectionState.PENDING;
        if (e.state == SectionState.PENDING) {
            e.everMeshed = false;
        }
        return e.generation;
    }

    /** Current generation, or -1 when the section is not tracked. */
    public long generation(SectionKey key) {
        Entry e = entries.get(key);
        return e == null ? -1L : e.generation;
    }

    /** State, or {@code null} when absent/disposed. */
    public SectionState state(SectionKey key) {
        Entry e = entries.get(key);
        return e == null ? null : e.state;
    }

    public boolean isTracked(SectionKey key) {
        return entries.containsKey(key);
    }

    public int size() {
        return entries.size();
    }

    /** Snapshot of tracked keys, for full invalidation after reload. */
    public java.util.List<SectionKey> keys() {
        return java.util.List.copyOf(entries.keySet());
    }

    /**
     * Pending/Stale -&gt; Meshing for exactly {@code generation}. Returns
     * false when the request is already obsolete (generation moved on, or
     * the section left range), which is how queued work is dropped under
     * backpressure instead of being meshed pointlessly (spec 3.3).
     */
    public boolean beginMeshing(SectionKey key, long generation) {
        Entry e = entries.get(key);
        if (e == null || e.generation != generation) {
            return false;
        }
        if (e.state != SectionState.PENDING && e.state != SectionState.STALE) {
            return false;
        }
        e.state = SectionState.MESHING;
        return true;
    }

    /**
     * Meshing finished. Accepted only at the captured generation; a stale
     * result is discarded and the section goes back to Pending/Stale for
     * re-meshing at its newer generation (spec 3.2). {@code empty} means
     * the mesh had no geometry in any layer.
     */
    public boolean completeMeshing(SectionKey key, long generation, boolean empty) {
        Entry e = entries.get(key);
        if (e == null) {
            return false;
        }
        if (e.generation != generation) {
            // Stale completion must not clobber newer state (audit 26.28).
            return false;
        }
        e.everMeshed = true;
        e.state = empty ? SectionState.EMPTY : SectionState.READY;
        return true;
    }

    /** Worker failure containment (spec 4.6): mark, do not crash, no retry loop. */
    public boolean failMeshing(SectionKey key, long generation) {
        Entry e = entries.get(key);
        if (e == null || e.generation != generation) {
            return false;
        }
        e.state = SectionState.FAILED;
        return true;
    }

    /** Any state -&gt; Disposed. Caller frees GPU buffers for the key. */
    public boolean dispose(SectionKey key) {
        return entries.remove(key) != null;
    }

    /** Full reset for dimension change / disconnect (spec 3.2). */
    public int disposeAll() {
        int n = entries.size();
        entries.clear();
        return n;
    }

    public Map<SectionState, Integer> countsByState() {
        Map<SectionState, Integer> counts = new EnumMap<>(SectionState.class);
        for (SectionState s : SectionState.values()) {
            counts.put(s, 0);
        }
        for (Entry e : entries.values()) {
            counts.merge(e.state, 1, Integer::sum);
        }
        return counts;
    }

    /**
     * Fraction of {@code visible} sections that are Ready or Empty.
     * Untracked visible sections count against coverage: suppressing
     * vanilla while a visible section is unknown would leave a hole.
     * An empty visible set is full coverage by definition.
     */
    public double coverage(Collection<SectionKey> visible) {
        if (visible.isEmpty()) {
            return 1.0;
        }
        int ok = 0;
        for (SectionKey key : visible) {
            Entry e = entries.get(key);
            if (e != null && e.state.drawableOrEmpty()) {
                ok++;
            }
        }
        return (double) ok / visible.size();
    }
}
