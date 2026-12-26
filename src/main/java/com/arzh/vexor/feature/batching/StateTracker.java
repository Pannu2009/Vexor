/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Remembers the last applied {@link RenderState} and reports only the fields
 * that must change for the next draw — the state-change reduction half of
 * this module. Redundant binds/sets are the common case in naive per-object
 * rendering; this turns them into a single record comparison.
 *
 * <p>Starts (and returns, via {@link #invalidate()}) in "unknown" state: the
 * next {@link #apply(RenderState)} reports every field. Invalidate whenever
 * code outside this tracker may have touched pipeline state — frame start if
 * other renderers ran, after GUI/HUD passes, after context/shader reloads.
 * Forgetting to invalidate is the one way this class can produce wrong
 * output, so the executor offers invalidate-on-execute.
 *
 * <p>Not thread-safe: one tracker per render thread/context, by design.
 */
public final class StateTracker {

    /** Cumulative counters since construction or {@link #resetStats()}. */
    public record Stats(long applyCalls, long fieldSetsEmitted,
                        long redundantFieldSetsAvoided, long invalidations) {
    }

    private RenderState current; // null = unknown
    private long applyCalls;
    private long fieldSetsEmitted;
    private long redundantFieldSetsAvoided;
    private long invalidations;

    /**
     * Diff {@code next} against the tracked state, adopt {@code next} as
     * current, and return the fields the caller must actually apply, in
     * {@link RenderState#diffFrom(RenderState)} order. Empty means the
     * hardware already matches: apply nothing.
     *
     * <p>Calling this asserts the caller really will apply every returned
     * field before drawing. If applying can fail part-way, do not use this:
     * {@link BatchExecutor} uses a peek/commit split so a failed sink never
     * leaves the tracker believing an unapplied state, and invalidates on
     * any sink exception. Calling {@code apply} without applying the diff
     * desyncs the tracker from the hardware silently.
     */
    public List<StateChange> apply(RenderState next) {
        List<StateChange> diff = diff(next);
        commit(next, diff);
        return diff;
    }

    /** Peek at the diff for {@code next}; adopts nothing, counts nothing. */
    List<StateChange> diff(RenderState next) {
        Objects.requireNonNull(next, "next");
        return next.diffFrom(current);
    }

    /**
     * Adopt {@code next} and credit the counters. Executor-only: call only
     * after every field in {@code diff} was successfully applied, so a
     * failed diff is never credited as emitted/applied.
     */
    void commit(RenderState next, List<StateChange> diff) {
        applyCalls++;
        fieldSetsEmitted += diff.size();
        if (current != null) {
            redundantFieldSetsAvoided += RenderState.FIELD_COUNT - diff.size();
        }
        current = next;
    }

    /** Forget the tracked state; next apply re-emits every field. */
    public void invalidate() {
        current = null;
        invalidations++;
    }

    /** Currently tracked state, empty if unknown/invalidated. */
    public Optional<RenderState> current() {
        return Optional.ofNullable(current);
    }

    public Stats stats() {
        return new Stats(applyCalls, fieldSetsEmitted,
                redundantFieldSetsAvoided, invalidations);
    }

    public void resetStats() {
        applyCalls = 0;
        fieldSetsEmitted = 0;
        redundantFieldSetsAvoided = 0;
        invalidations = 0;
    }
}
