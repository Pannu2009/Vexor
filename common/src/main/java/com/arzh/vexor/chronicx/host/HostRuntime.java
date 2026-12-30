package com.arzh.vexor.chronicx.host;

import com.arzh.vexor.chronicx.host.core.FrameBudget;
import com.arzh.vexor.chronicx.host.core.HostConfig;
import com.arzh.vexor.chronicx.host.core.HostDiagnostics;
import com.arzh.vexor.chronicx.host.core.HostMode;
import com.arzh.vexor.chronicx.host.core.Invalidation;
import com.arzh.vexor.chronicx.host.core.MeshRequestQueue;
import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.host.core.SectionRegistry;
import com.arzh.vexor.chronicx.host.core.SectionState;
import com.arzh.vexor.chronicx.host.core.SuppressionPolicy;
import com.arzh.vexor.chronicx.host.core.VanillaRebuildGuard;
import com.arzh.vexor.chronicx.pipeline.MeshOutcome;
import com.arzh.vexor.chronicx.pipeline.MeshPipeline;
import com.arzh.vexor.chronicx.pipeline.MissingNeighbourPolicy;
import com.arzh.vexor.chronicx.pipeline.PipelineBridge;
import com.arzh.vexor.chronicx.pipeline.SectionCoord;
import com.arzh.vexor.chronicx.pipeline.WorldProbe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Game-free host runtime: the glue between the host core
 * ({@link SectionRegistry}, {@link MeshRequestQueue},
 * {@link SuppressionPolicy}) and the meshing pipeline
 * ({@link PipelineBridge} over {@link MeshPipeline}).
 *
 * <p>One {@link #tick} on the main/render thread does, in order:
 * <ol>
 *   <li>drain finished mesh outcomes under the upload budget and fold them
 *       into the registry (stale generations are discarded, failures are
 *       contained per section);</li>
 *   <li>capture snapshots for queued sections under the snapshot budget
 *       through the caller-supplied {@link WorldProbe} and submit them to
 *       the worker pipeline;</li>
 *   <li>evaluate the suppression policy for this frame and return the
 *       verdict. In {@link HostMode#OBSERVE} (the default) the verdict is
 *       always observe-only: vanilla keeps drawing, nothing here can
 *       suppress it.</li>
 * </ol>
 *
 * <p>The visible set is fed in by the platform adapter via
 * {@link #setVisibleSections}; sections in it are entered into the
 * registry and queued for meshing nearest-first. Sections that leave the
 * visible set are <em>not</em> disposed here — disposal is the adapter's
 * call (chunk unload / out of range), because a section briefly outside
 * the frustum still holds a valid mesh.
 *
 * <p>Main-thread only, like the registry and queue it owns. The only
 * cross-thread traffic is inside {@link MeshPipeline}.
 *
 * <p>Author: ChronicX host wiring lane A, 2026-12-28. Own code, written
 * against the chronicx pipeline/host-core APIs in this tree.
 */
public final class HostRuntime implements AutoCloseable {

    /** Notified on the main thread for every drained mesh outcome. */
    @FunctionalInterface
    public interface OutcomeListener {
        /**
         * @param outcome  the drained outcome
         * @param accepted true when the registry accepted it at its
         *                 generation (completed mesh is now READY/EMPTY);
         *                 false for stale, cancelled, rejected or failed
         *                 outcomes. Upload lanes should only consume
         *                 accepted, completed outcomes.
         */
        void onOutcome(MeshOutcome outcome, boolean accepted);
    }

    /** Per-tick counters, for diagnostics and tests. */
    public record TickResult(SuppressionPolicy.Verdict verdict,
                             int outcomesDrained,
                             int outcomesAccepted,
                             int snapshotsSubmitted,
                             int snapshotsDeferred,
                             double visibleCoverage) {
    }

    private final HostConfig config;
    private final SectionRegistry registry = new SectionRegistry();
    private final MeshRequestQueue queue;
    private final MeshPipeline pipeline;
    private final PipelineBridge bridge;
    private final SuppressionPolicy policy = new SuppressionPolicy();
    private final HostDiagnostics diagnostics = new HostDiagnostics();
    private final FrameBudget snapshotBudget;
    private final boolean ownsPipeline;

    private final Set<SectionKey> visible = new LinkedHashSet<>();
    private OutcomeListener outcomeListener;
    private MissingNeighbourPolicy neighbourPolicy = MissingNeighbourPolicy.SAFE_FALLBACK;
    private boolean smoothLighting = true;
    private SuppressionPolicy.Verdict lastVerdict;
    private boolean closed;
    private double cachedCoverage = 1.0;
    private boolean coverageDirty = true;

    /** Runtime with its own worker pipeline sized from {@code config}. */
    public HostRuntime(HostConfig config) {
        this(config, new MeshPipeline(
                config.resolvedWorkerThreads(Runtime.getRuntime().availableProcessors()),
                Math.min(64, config.maxQueuedMeshRequests())), true);
    }

    /** Runtime over a caller-owned pipeline (tests, shared workers). */
    public HostRuntime(HostConfig config, MeshPipeline pipeline) {
        this(config, pipeline, false);
    }

    private HostRuntime(HostConfig config, MeshPipeline pipeline, boolean ownsPipeline) {
        this.config = Objects.requireNonNull(config, "config");
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.ownsPipeline = ownsPipeline;
        this.bridge = new PipelineBridge(pipeline);
        this.queue = new MeshRequestQueue(config.maxQueuedMeshRequests());
        this.snapshotBudget = FrameBudget.ofMillisAndBytes(
                config.snapshotBudgetMillis(), Long.MAX_VALUE);
    }

    // -- configuration ---------------------------------------------------

    public HostConfig config() {
        return config;
    }

    public HostMode mode() {
        return config.mode();
    }

    public void setOutcomeListener(OutcomeListener listener) {
        this.outcomeListener = listener;
    }

    /**
     * Shell policy for snapshot capture. Default
     * {@link MissingNeighbourPolicy#SAFE_FALLBACK}: a section at the edge
     * of the loaded area meshes with an air shell and is re-meshed when
     * the neighbour arrives and invalidates it, instead of waiting.
     */
    public void setNeighbourPolicy(MissingNeighbourPolicy policy) {
        this.neighbourPolicy = Objects.requireNonNull(policy, "policy");
    }

    public void setSmoothLighting(boolean smoothLighting) {
        this.smoothLighting = smoothLighting;
    }

    // -- section lifecycle -----------------------------------------------

    /**
     * Track a section and queue it for meshing if it needs a mesh.
     * Returns true when the section was newly entered.
     */
    public boolean enterSection(SectionKey key,
                                double camX, double camY, double camZ,
                                double lookX, double lookY, double lookZ) {
        boolean entered = registry.enter(key);
        if (entered) {
            diagnostics.sectionsEntered++;
            coverageDirty = true;
        }
        queueIfNeeded(key, camX, camY, camZ, lookX, lookY, lookZ);
        return entered;
    }

    /**
     * Replace the visible set (the visible-set feed). Every visible
     * section is entered and, when pending/stale, queued nearest-first.
     * Returns the ready-or-empty coverage of the new visible set.
     */
    public double setVisibleSections(Collection<SectionKey> sections,
                                     double camX, double camY, double camZ,
                                     double lookX, double lookY, double lookZ) {
        Objects.requireNonNull(sections, "sections");
        visible.clear();
        visible.addAll(sections);
        // Coverage is measured against this full set, uncapped. Queue
        // offers per refresh are bounded (the feed is nearest-first, and
        // the next refresh re-offers whatever is still pending), so a
        // render-distance-32 visible set cannot turn one refresh into
        // tens of thousands of queue operations.
        int offerBudget = Math.max(1024, config.maxQueuedMeshRequests() * 2);
        int offers = 0;
        for (SectionKey key : visible) {
            if (registry.enter(key)) {
                diagnostics.sectionsEntered++;
            }
            if (offers < offerBudget
                    && queueIfNeeded(key, camX, camY, camZ, lookX, lookY, lookZ)) {
                offers++;
            }
        }
        coverageDirty = true;
        return coverage();
    }

    public Set<SectionKey> visibleSections() {
        return Set.copyOf(visible);
    }

    /**
     * Ready-or-empty fraction of the full current visible set, 0..1.
     * Cached: recomputed only after a state change, so asking every frame
     * over a tens-of-thousands visible set is O(1) in the steady state.
     */
    public double coverage() {
        if (coverageDirty) {
            cachedCoverage = registry.coverage(visible);
            coverageDirty = false;
        }
        return cachedCoverage;
    }

    /** State of one section, or null when untracked. */
    public SectionState sectionState(SectionKey key) {
        return registry.state(key);
    }

    /**
     * True when vanilla may skip rebuilding this section because ChronicX
     * is suppressing terrain draws and already has a ready/empty mesh for
     * it. {@code suppressing} must be the draw bridge's live verdict, not
     * just SUPPRESS mode: skipping while vanilla still draws would leave
     * stale vanilla geometry on screen.
     */
    public boolean shouldSkipVanillaRebuild(SectionKey key, boolean suppressing) {
        return mode() == HostMode.SUPPRESS
                && VanillaRebuildGuard.shouldSkip(suppressing, registry.state(key));
    }

    /** True when the whole vanilla compile pass may be skipped. */
    public boolean shouldSkipVanillaCompileAll(boolean suppressing) {
        return mode() == HostMode.SUPPRESS
                && VanillaRebuildGuard.shouldSkipCompileAll(suppressing, coverage());
    }

    /**
     * A block changed: invalidate every section whose mesh samples it
     * (1-8 sections, see {@link Invalidation#forBlockChange}), cancel
     * their queued worker jobs at the old generation, and re-queue the
     * tracked ones for re-meshing.
     */
    public void invalidateBlock(int blockX, int blockY, int blockZ,
                                double camX, double camY, double camZ,
                                double lookX, double lookY, double lookZ) {
        for (SectionKey key : Invalidation.forBlockChange(blockX, blockY, blockZ)) {
            invalidateSection(key, camX, camY, camZ, lookX, lookY, lookZ);
        }
    }

    /** Invalidate one tracked section; untracked sections stay absent. */
    public void invalidateSection(SectionKey key,
                                  double camX, double camY, double camZ,
                                  double lookX, double lookY, double lookZ) {
        long generation = registry.invalidate(key);
        if (generation < 0) {
            return;
        }
        diagnostics.invalidations++;
        coverageDirty = true;
        pipeline.invalidate(toCoord(key), generation);
        queueIfNeeded(key, camX, camY, camZ, lookX, lookY, lookZ);
    }

    /** Drop a section entirely (chunk unload / out of range). */
    public boolean disposeSection(SectionKey key) {
        queue.remove(key);
        pipeline.cancelQueued(toCoord(key));
        visible.remove(key);
        boolean disposed = registry.dispose(key);
        if (disposed) {
            diagnostics.sectionsDisposed++;
            coverageDirty = true;
        }
        return disposed;
    }

    /** Full reset for dimension change / disconnect. Pipeline stays up. */
    public void reset() {
        diagnostics.sectionsDisposed += registry.disposeAll();
        queue.clear();
        visible.clear();
        coverageDirty = true;
        policy.reset();
        lastVerdict = null;
    }

    /** Returns true when an offer was attempted (section needs a mesh). */
    private boolean queueIfNeeded(SectionKey key,
                               double camX, double camY, double camZ,
                               double lookX, double lookY, double lookZ) {
        SectionState state = registry.state(key);
        if (state != SectionState.PENDING && state != SectionState.STALE) {
            return false;
        }
        double priority = MeshRequestQueue.priorityFor(
                key, camX, camY, camZ, lookX, lookY, lookZ);
        if (queue.offer(key, registry.generation(key), priority)) {
            diagnostics.meshRequestsOffered++;
        }
        return true;
    }

    // -- per-frame work ----------------------------------------------------

    /**
     * Drain outcomes, capture+submit queued snapshots, evaluate policy.
     *
     * @param probe            main-thread world access for snapshot capture;
     *                         may be null when no level is loaded (then no
     *                         captures happen and the verdict falls back)
     * @param drawSinkReady    the draw lane can actually draw every layer;
     *                         pass false until that lane is wired
     * @param rendererConflict another terrain renderer owns the frame
     */
    public TickResult tick(WorldProbe probe,
                           double camX, double camY, double camZ,
                           double lookX, double lookY, double lookZ,
                           boolean drawSinkReady, boolean rendererConflict) {
        if (closed) {
            throw new IllegalStateException("HostRuntime is closed");
        }
        int[] drained = drainOutcomes(camX, camY, camZ, lookX, lookY, lookZ);
        int[] submitted = probe == null || config.mode() == HostMode.OFF
                ? new int[]{0, 0}
                : captureQueued(probe, camX, camY, camZ, lookX, lookY, lookZ);

        double coverage = coverage();
        SuppressionPolicy.Verdict verdict = policy.evaluate(
                config, coverage, drawSinkReady, rendererConflict, probe != null);
        lastVerdict = verdict;
        switch (verdict.decision()) {
            case OBSERVE_ONLY -> diagnostics.framesObserved++;
            case SUPPRESS_AND_DRAW -> diagnostics.framesSuppressed++;
            case FALLBACK_TO_VANILLA -> diagnostics.framesFellBack++;
            case VANILLA_IDLE -> {
                // OFF mode: no frame counters move.
            }
        }
        return new TickResult(verdict, drained[0], drained[1],
                submitted[0], submitted[1], coverage);
    }

    /** Returns {drained, accepted}. */
    private int[] drainOutcomes(double camX,double camY,double camZ,double lookX,double lookY,double lookZ) {
        long budgetNanos = (long) (config.uploadBudgetMillis() * 1_000_000.0);
        List<MeshOutcome> outcomes = pipeline.drainCompleted(Integer.MAX_VALUE, budgetNanos);
        if (!outcomes.isEmpty()) {
            coverageDirty = true;
        }
        int accepted = 0;
        for (MeshOutcome outcome : outcomes) {
            SectionKey key = toKey(outcome.coord());
            boolean ok = false;
            switch (outcome.status()) {
                case COMPLETED -> {
                    ok = registry.completeMeshing(
                            key, outcome.generation(), outcome.isEmptyMesh());
                    if (ok) {
                        accepted++;
                        diagnostics.meshResultsAccepted++;
                    } else {
                        diagnostics.meshResultsDiscardedStale++;
                    }
                }
                case FAILED -> {
                    registry.failMeshing(key, outcome.generation());
                    registry.invalidate(key); // retryable, not permanent hole
                    diagnostics.meshFailures++;
                }
                case SUPERSEDED, CANCELLED, REJECTED -> {
                    diagnostics.meshResultsDiscardedStale++;
                    // A rejected job never meshed: if the registry still
                    // thinks it is meshing at this generation, put it back
                    // to pending so a later tick retries it.
                    if (outcome.status() == MeshOutcome.Status.REJECTED
                            && registry.state(key) == SectionState.MESHING
                            && registry.generation(key) == outcome.generation()) {
                        registry.invalidate(key);
                    }
                }
            }
            if (outcomeListener != null) {
                outcomeListener.onOutcome(outcome, ok);
            }
            // Recovery: pending/stale after drain re-queues immediately,
            // no waiting for camera-section crossing (audit 26.28).
            queueIfNeeded(key, camX, camY, camZ, lookX, lookY, lookZ);
        }
        return new int[]{outcomes.size(), accepted};
    }

    /** Returns {submitted, deferred}. */
    private int[] captureQueued(WorldProbe probe,
                                double camX, double camY, double camZ,
                                double lookX, double lookY, double lookZ) {
        snapshotBudget.beginFrame();
        int submitted = 0;
        List<MeshRequestQueue.Request> deferred = new ArrayList<>();
        MeshRequestQueue.Request request;
        while (snapshotBudget.hasRoom() && pipeline.metrics().queued() < 64 && (request = queue.poll()) != null) {
            SectionKey key = request.key();
            // Stale queue entries (generation moved on, section disposed or
            // already meshing/ready) are dropped, not captured.
            if (registry.generation(key) != request.generation()) {
                continue;
            }
            SectionCoord coord = toCoord(key);
            if (!probe.isSectionLoaded(coord)) {
                // Centre chunk not loaded yet: keep it queued for a later
                // tick instead of failing it. Re-offered after the loop so
                // this tick cannot spin on it.
                deferred.add(request);
                continue;
            }
            if (!registry.beginMeshing(key, request.generation())) {
                continue;
            }
            PipelineBridge.Submission submission;
            try {
                submission = bridge.captureAndSubmit(coord, request.generation(), probe,
                        neighbourPolicy,
                        new MeshPipeline.Options(request.priority(), smoothLighting, false));
            } catch (RuntimeException e) {
                // Capture blew up (probe failure): contain per section,
                // same as a worker failure. Vanilla is unaffected.
                registry.failMeshing(key, request.generation());
                diagnostics.meshFailures++;
                continue;
            }
            if (submission.result() == PipelineBridge.CaptureResult.SUBMITTED) {
                submitted++;
            } else {
                // Loaded a moment ago, shell/centre gone now: reset to
                // pending at a fresh generation and retry next tick.
                long generation = registry.invalidate(key);
                if (generation >= 0) {
                    deferred.add(new MeshRequestQueue.Request(
                            key, generation, request.priority()));
                }
            }
            snapshotBudget.spendBytes(1L);
        }
        for (MeshRequestQueue.Request request2 : deferred) {
            queue.offer(request2.key(), request2.generation(), request2.priority());
        }
        return new int[]{submitted, deferred.size()};
    }

    // -- accessors / diagnostics -------------------------------------------

    public SectionRegistry registry() {
        return registry;
    }

    public MeshRequestQueue queue() {
        return queue;
    }

    public MeshPipeline pipeline() {
        return pipeline;
    }

    public PipelineBridge bridge() {
        return bridge;
    }

    public HostDiagnostics diagnostics() {
        return diagnostics;
    }

    public SuppressionPolicy.Verdict lastVerdict() {
        return lastVerdict;
    }

    public HostDiagnostics.Snapshot diagnosticsSnapshot() {
        return diagnostics.snapshot(registry, queue, coverage(),
                lastVerdict == null ? null : lastVerdict.decision());
    }

    public String summaryLine() {
        return diagnostics.summaryLine(diagnosticsSnapshot())
                + " mode=" + config.mode()
                + " visible=" + visible.size()
                + " pipeline=" + pipeline.metrics();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        reset();
        if (ownsPipeline) {
            pipeline.close();
        }
    }

    // -- coordinate conversion (host core <-> pipeline) ---------------------

    public static SectionCoord toCoord(SectionKey key) {
        return new SectionCoord(key.x(), key.y(), key.z());
    }

    public static SectionKey toKey(SectionCoord coord) {
        return new SectionKey(coord.x(), coord.y(), coord.z());
    }
}
