/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

import java.util.List;
import java.util.Objects;

/**
 * Executes a {@link BatchPlanner.Plan} through integrator-supplied sinks.
 * This is the only seam to real graphics code: the module itself has no
 * Minecraft/GL dependency, so the planner/tracker stay unit-testable and the
 * sink is where RenderType/shader/texture binding lives.
 *
 * <p>One executor (and its tracker) per render context, render-thread only:
 * do not share across contexts, interleave executors on one tracker, or
 * call {@code execute} reentrantly from inside a sink (reentry is rejected).
 *
 * <p><b>Failure contract.</b> If any sink throws, the tracker is invalidated
 * (hardware state is unknown: a diff may be partly applied, so neither the
 * old nor the target state can be trusted — never rolled back) and the
 * original exception propagates unwrapped. No {@link ExecutionStats} is
 * returned. A failed {@code execute} is <em>not resumable</em>: batches
 * already drawn stay drawn, so blindly retrying the same plan double-draws
 * them (visibly wrong for transparent content). The next successful execute
 * re-applies the full state for its first batch; no manual
 * {@code invalidate()} is needed after a sink exception. A {@code DrawSink}
 * throw after state was fully applied invalidates too — conservative, and
 * cheap (one full apply).
 */
public final class BatchExecutor {

    /**
     * Applies one changed field of {@code target} to the real pipeline.
     * Must change exactly that field and nothing else (no
     * {@code setupRenderState()}-style side effects: a shader bind that
     * unbinds textures, or a blend setup that toggles depth, desyncs the
     * tracker). An id of {@code -1} in {@code target} means explicitly
     * unbind, never "leave current".
     */
    @FunctionalInterface
    public interface StateSink {
        void apply(StateChange change, RenderState target);
    }

    /**
     * Issues actual draw calls. Draws must be state-neutral: binding
     * buffers/VAOs, setting per-item uniforms that outlive the draw, or
     * drawing other content mid-plan all change hardware the tracker cannot
     * see — if a draw cannot guarantee neutrality, call
     * {@code tracker.invalidate()} before returning. {@code drawMerged} must
     * concatenate geometry in {@code batch.items()} order (load-bearing for
     * transparent/ordered batches); {@code mergeable=true} on strip/fan
     * topologies additionally asserts the integrator handles restart/
     * degenerate stitching and index-base offsetting.
     */
    public interface DrawSink {
        /** One merged draw for the whole batch (geometry already combined). */
        void drawMerged(Batch batch);

        /** One draw for a single non-mergeable item. */
        void drawItem(DrawItem item);
    }

    /** What one execution actually cost. */
    public record ExecutionStats(int batches, int drawCalls, int fieldSetsApplied) {
    }

    private final StateTracker tracker;
    private boolean executing;

    public BatchExecutor(StateTracker tracker) {
        this.tracker = Objects.requireNonNull(tracker, "tracker");
    }

    public StateTracker tracker() {
        return tracker;
    }

    /**
     * Execute without invalidating first. Only correct if nothing outside
     * this executor's tracker touched pipeline state since the last execute.
     */
    public ExecutionStats execute(BatchPlanner.Plan plan, StateSink stateSink, DrawSink drawSink) {
        return execute(plan, stateSink, drawSink, false);
    }

    /**
     * @param invalidateFirst true when external code may have changed state
     *                        (typical at frame start): forces a full apply for
     *                        the first batch instead of trusting the cache
     */
    public ExecutionStats execute(BatchPlanner.Plan plan, StateSink stateSink,
                                  DrawSink drawSink, boolean invalidateFirst) {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(stateSink, "stateSink");
        Objects.requireNonNull(drawSink, "drawSink");
        if (executing) {
            throw new IllegalStateException("reentrant execute from inside a sink");
        }
        executing = true;
        try {
            if (invalidateFirst) {
                tracker.invalidate();
            }
            int drawCalls = 0;
            int fieldSets = 0;
            for (Batch batch : plan.batches()) {
                // Peek, apply through the sink, commit only on full success:
                // a sink throwing mid-diff must not adopt the target state
                // or credit the counters for fields never applied.
                List<StateChange> diff = tracker.diff(batch.state());
                for (StateChange change : diff) {
                    stateSink.apply(change, batch.state());
                }
                tracker.commit(batch.state(), diff);
                fieldSets += diff.size();
                if (batch.mergeable()) {
                    drawSink.drawMerged(batch);
                    drawCalls++;
                } else {
                    for (DrawItem item : batch.items()) {
                        drawSink.drawItem(item);
                        drawCalls++;
                    }
                }
            }
            return new ExecutionStats(plan.batches().size(), drawCalls, fieldSets);
        } catch (Throwable failure) {
            // Partial application means hardware matches neither the old nor
            // the target state. Invalidate (never roll back) so the next
            // execute re-applies everything, then propagate unwrapped.
            tracker.invalidate();
            throw failure;
        } finally {
            executing = false;
        }
    }
}
