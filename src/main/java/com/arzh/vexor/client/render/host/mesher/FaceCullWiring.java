package com.arzh.vexor.client.render.host.mesher;

import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.culling.CullCoordinator;
import com.arzh.vexor.culling.CullCounters;
import com.arzh.vexor.culling.CullDecision;
import com.arzh.vexor.culling.CullGate;
import com.arzh.vexor.culling.CullVerdict;
import com.arzh.vexor.culling.DistancePolicy;
import com.arzh.vexor.culling.EntitySkipAdvice;
import com.arzh.vexor.culling.FaceCullJudge;
import com.arzh.vexor.culling.NeighbourCover;
import com.arzh.vexor.culling.SectionVisibility;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Owns the face-culling decision path used by {@link BlockMesher}:
 * {@link CellCoverAdapter} -&gt; {@link FaceCullJudge} -&gt;
 * {@link CullCoordinator} arbitration -&gt; draw / don't draw.
 *
 * <p>One instance = one shared {@link CullGate} and one shared
 * {@link CullCounters} feeding BOTH the judge and the coordinator, so
 * the gate and the counters can never split-brain between them (judge
 * culling while the coordinator thinks the feature is off, or counts
 * landing in two places). Build it once in the host and hand the same
 * instance to every mesher; {@link BlockMesher#BlockMesher()} creates a
 * private enabled one for callers that do not care.
 *
 * <p>Coordinator arbitration at mesh time: meshing bakes a section
 * before sight/distance/entity state exists for it, so the only domain
 * honestly decidable here is the face itself. The coordinator is fed
 * {@code UNKNOWN} section visibility (fails open: section draws),
 * {@code UNKNOWN} entity advice, {@code NaN} distance (unknown: no
 * distance skip can fire) and {@code exempt=false}, and only
 * {@link CullDecision#drawFace()} is consumed. Section-hidden, distance
 * and entity decisions stay with their own call sites later in the
 * frame; nothing here can skip an entity tick or a section draw. What
 * the coordinator adds on this path is the single precedence point:
 * gate-off overrides a CULL verdict, and the face verdict is the only
 * thing that can suppress the face.
 *
 * <p>Fail-open, in order: gate off -&gt; draw (counted as gate-off);
 * unknown/partial/air/fluid/cutout neighbour -&gt; draw; neighbour
 * lookup failure ({@code neighbour == null}) -&gt; draw (counted as a
 * lookup failure and as drawn-unknown); any runtime failure inside the
 * adapter/judge/coordinator -&gt; draw (counted as a fail-open error).
 * A face is suppressed only by a clean CULL verdict that survives
 * arbitration.
 *
 * <p>Thread-safe: gate and counters are atomic, judge/coordinator are
 * stateless apart from them. One wiring may serve many concurrent
 * meshers; counter atomics are the only shared-write contention.
 */
public final class FaceCullWiring {

    private final CullGate gate;
    private final CullCounters counters;
    private final FaceCullJudge judge;
    private final CullCoordinator coordinator;
    private final AtomicLong failOpenErrors = new AtomicLong();
    private final AtomicLong neighbourLookupFailures = new AtomicLong();

    /**
     * @param distance policy handed to the coordinator. The mesh path
     *                 passes unknown distance, so this never fires
     *                 here; supply the real policy if the host also
     *                 arbitrates entity decisions through
     *                 {@link #coordinator()}.
     */
    public FaceCullWiring(CullGate gate, CullCounters counters,
                          DistancePolicy distance) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.counters = Objects.requireNonNull(counters, "counters");
        Objects.requireNonNull(distance, "distance");
        this.judge = new FaceCullJudge(gate, counters);
        this.coordinator = new CullCoordinator(gate, counters, distance);
    }

    /** Wiring with fresh gate/counters and the given distance policy. */
    public static FaceCullWiring of(boolean enabled, DistancePolicy distance) {
        return new FaceCullWiring(new CullGate(enabled), new CullCounters(), distance);
    }

    /**
     * Mesh-only wiring: enabled, fresh counters. The distance policy is
     * the smallest legal one and is inert on this path (distance is
     * always unknown at mesh time); hosts that arbitrate entities
     * through the coordinator must use {@link #of} with a real policy.
     */
    public static FaceCullWiring meshOnly() {
        return of(true, DistancePolicy.fromRenderDistance(1));
    }

    /**
     * Should the face of {@code self} facing {@code neighbour} be
     * emitted? {@code neighbour == null} means the snapshot lookup
     * failed; that draws. Never throws for culling reasons.
     */
    public boolean drawFace(CellView self, CellView neighbour) {
        try {
            if (neighbour == null) {
                neighbourLookupFailures.incrementAndGet();
            }
            NeighbourCover cover = CellCoverAdapter.neighbourCover(neighbour);
            CullVerdict verdict = judge.judge(
                    CellCoverAdapter.selfKind(self),
                    CellCoverAdapter.selfMaterial(self),
                    cover);
            CullDecision decision = coordinator.decide(
                    SectionVisibility.UNKNOWN,
                    verdict,
                    EntitySkipAdvice.UNKNOWN,
                    Double.NaN,
                    false);
            return decision.drawFace();
        } catch (RuntimeException failure) {
            // Doubt draws. The counter is the only trace; meshing a
            // section must not die over one face decision.
            failOpenErrors.incrementAndGet();
            return true;
        }
    }

    public CullGate gate() {
        return gate;
    }

    public CullCounters counters() {
        return counters;
    }

    /** For host call sites that arbitrate the other domains. */
    public CullCoordinator coordinator() {
        return coordinator;
    }

    /** Flip the shared gate; off = every face draws, counted gate-off. */
    public void setEnabled(boolean enabled) {
        gate.setEnabled(enabled);
    }

    public boolean enabled() {
        return gate.enabled();
    }

    /** Counter snapshot for overlay/debug: culling counts + fail-open. */
    public Stats stats() {
        return new Stats(counters.snapshot(),
                failOpenErrors.get(), neighbourLookupFailures.get());
    }

    public record Stats(CullCounters.Snapshot culling,
                        long failOpenErrors,
                        long neighbourLookupFailures) {
    }
}
