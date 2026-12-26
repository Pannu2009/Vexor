package com.arzh.vexor.culling;

import java.util.Set;

/** Plain-Java harness, no framework. */
public final class FaceCullingTests {

    private static int checks;
    private static int failures;

    private static void check(boolean cond, String name) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {
        CullGate gate = new CullGate(true);
        CullCounters counters = new CullCounters();
        FaceCullJudge judge = new FaceCullJudge(gate, counters);

        check(judge.judge(CoverKind.OPAQUE, 1, NeighbourCover.opaqueFull(2)) == CullVerdict.CULL,
                "full opaque neighbour culls");
        check(judge.judge(CoverKind.TRANSLUCENT, 7,
                new NeighbourCover(CoverKind.TRANSLUCENT, FaceCoverMask.FULL, 7)) == CullVerdict.CULL,
                "identical translucent neighbour culls internal face");
        check(judge.judge(CoverKind.TRANSLUCENT, 7,
                new NeighbourCover(CoverKind.TRANSLUCENT, FaceCoverMask.FULL, 8)) == CullVerdict.DRAW,
                "different translucent neighbour draws");
        check(judge.judge(CoverKind.TRANSLUCENT, 0,
                new NeighbourCover(CoverKind.TRANSLUCENT, FaceCoverMask.FULL, 0)) == CullVerdict.DRAW,
                "unclaimed material identity never matches");
        check(judge.judge(CoverKind.OPAQUE, 1, NeighbourCover.empty()) == CullVerdict.DRAW,
                "empty neighbour draws");
        check(judge.judge(CoverKind.OPAQUE, 1, NeighbourCover.unknown()) == CullVerdict.DRAW,
                "unknown neighbour fail-open draws");
        check(judge.judge(CoverKind.OPAQUE, 1, new NeighbourCover(CoverKind.OPAQUE,
                FaceCoverMask.rectangle(0, 0, 4, 2), 2)) == CullVerdict.DRAW,
                "half-covering opaque neighbour draws");
        check(judge.judge(CoverKind.OPAQUE, 1, new NeighbourCover(CoverKind.OPAQUE,
                FaceCoverMask.rectangle(0, 0, 2, 4).union(FaceCoverMask.rectangle(2, 0, 4, 4)), 2))
                == CullVerdict.CULL, "two halves union to full cover culls");
        check(FaceCoverMask.FULL.coversFully() && FaceCoverMask.FULL.coveredCells() == 16,
                "full mask is 16 cells");
        check(FaceSide.WEST.opposite() == FaceSide.EAST
                && FaceSide.UP.opposite() == FaceSide.DOWN
                && FaceSide.NORTH.opposite() == FaceSide.SOUTH, "face opposites");

        gate.setEnabled(false);
        check(judge.judge(CoverKind.OPAQUE, 1, NeighbourCover.opaqueFull(2)) == CullVerdict.DRAW,
                "gate off draws");
        gate.setEnabled(true);

        DistancePolicy policy = DistancePolicy.fromRenderDistance(8);
        CullCoordinator coord = new CullCoordinator(gate, counters, policy);

        CullDecision d = coord.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                EntitySkipAdvice.UNKNOWN, 10, false);
        check(d.drawSection() && d.drawFace() && d.renderEntity() && d.tickEntity(),
                "visible near unknown-advice does all work");

        d = coord.decide(SectionVisibility.HIDDEN, CullVerdict.DRAW,
                EntitySkipAdvice.DO_ALL, 10, false);
        check(!d.drawSection() && !d.drawFace() && !d.renderEntity() && d.tickEntity(),
                "section hidden skips draw+render, never tick");

        d = coord.decide(SectionVisibility.UNKNOWN, CullVerdict.CULL,
                EntitySkipAdvice.UNKNOWN, 10, false);
        check(d.drawSection() && !d.drawFace() && d.renderEntity() && d.tickEntity(),
                "unknown section draws, face cull stays face-local");

        d = coord.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                EntitySkipAdvice.UNKNOWN, 500, false);
        check(d.drawSection() && !d.renderEntity() && d.tickEntity(),
                "distance skips render only, tick default-off");

        d = coord.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                new EntitySkipAdvice(EntitySkipAdvice.Advice.SKIP, EntitySkipAdvice.Advice.DO_WORK),
                10, false);
        check(!d.renderEntity() && d.tickEntity(), "render advice never skips tick");

        d = coord.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                new EntitySkipAdvice(EntitySkipAdvice.Advice.DO_WORK, EntitySkipAdvice.Advice.SKIP),
                10, false);
        check(d.renderEntity() && !d.tickEntity(), "tick advice never skips render");

        d = coord.decide(SectionVisibility.HIDDEN, CullVerdict.CULL,
                new EntitySkipAdvice(EntitySkipAdvice.Advice.SKIP, EntitySkipAdvice.Advice.SKIP),
                500, true);
        check(d.drawSection() && d.drawFace() && d.renderEntity() && d.tickEntity()
                && d.reason() == CullDecision.Reason.EXEMPT, "exempt overrides everything");

        d = coord.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                EntitySkipAdvice.UNKNOWN, Double.NaN, false);
        check(d.renderEntity() && d.tickEntity(), "NaN distance fail-open");

        CullCoordinator optIn = new CullCoordinator(gate, counters,
                policy.withOptInTickLimit(256));
        d = optIn.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                EntitySkipAdvice.UNKNOWN, 300, false);
        check(!d.tickEntity() && !d.renderEntity(),
                "opt-in distance tick skip fires");
        d = optIn.decide(SectionVisibility.VISIBLE, CullVerdict.DRAW,
                EntitySkipAdvice.DO_ALL, 300, false);
        check(d.tickEntity(), "explicit DO_WORK advice blocks opt-in tick skip");

        gate.setEnabled(false);
        d = coord.decide(SectionVisibility.HIDDEN, CullVerdict.CULL,
                new EntitySkipAdvice(EntitySkipAdvice.Advice.SKIP, EntitySkipAdvice.Advice.SKIP),
                500, false);
        check(d.drawSection() && d.tickEntity()
                && d.reason() == CullDecision.Reason.FAIL_OPEN, "gate off coordinator fail-open");
        gate.setEnabled(true);

        check(SightAdapter.fromVisibleSet(Set.of("a"), "b", true) == SectionVisibility.UNKNOWN,
                "truncated walk: unvisited is unknown not hidden");
        check(SightAdapter.fromVisibleSet(Set.of("a"), "b", false) == SectionVisibility.HIDDEN,
                "complete walk: unvisited is hidden");
        check(SightAdapter.fromVisibleSet(Set.of("a"), "a", true) == SectionVisibility.VISIBLE,
                "visited section visible even if truncated");

        boolean threw = false;
        try {
            DistancePolicy.fromRenderDistance(0);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "zero render distance rejected");
        threw = false;
        try {
            policy.withOptInTickLimit(64);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "tick limit below render limit rejected");

        CullCounters.Snapshot snap = counters.snapshot();
        check(snap.facesCulled() >= 3 && snap.facesDrawnUnknown() >= 1
                && snap.exemptionsApplied() >= 1, "counters recorded");

        System.out.println("FaceCullingTests: " + checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
