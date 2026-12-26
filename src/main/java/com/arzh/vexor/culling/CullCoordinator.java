package com.arzh.vexor.culling;

import java.util.Objects;

/**
 * Single precedence point for section visibility, face culling, entity
 * render/tick skipping, and distance culling. Rules (design note):
 * gate-off/exempt/unknown fails open per domain; section-hidden skips
 * section draw and entity render but never entity tick; face cull is
 * face-local; distance skips render, and ticks only when opted in AND
 * tick advice agrees.
 */
public final class CullCoordinator {

    private final CullGate gate;
    private final CullCounters counters;
    private final DistancePolicy distance;

    public CullCoordinator(CullGate gate, CullCounters counters, DistancePolicy distance) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.distance = Objects.requireNonNull(distance, "distance");
    }

    /**
     * @param visibility section visibility from sight adapter
     * @param face       face verdict from {@link FaceCullJudge}
     * @param advice     entity advice from the tick part (UNKNOWN until then)
     * @param distanceBlocks subject distance from camera; NaN = unknown
     * @param exempt     subject must never be culled (player, boss, named...)
     */
    public CullDecision decide(SectionVisibility visibility, CullVerdict face,
                               EntitySkipAdvice advice, double distanceBlocks,
                               boolean exempt) {
        Objects.requireNonNull(visibility, "visibility");
        Objects.requireNonNull(face, "face");
        Objects.requireNonNull(advice, "advice");
        if (!gate.enabled()) {
            return CullDecision.allWork(CullDecision.Reason.FAIL_OPEN);
        }
        if (exempt) {
            counters.exemptionApplied();
            return CullDecision.allWork(CullDecision.Reason.EXEMPT);
        }

        boolean drawSection = visibility != SectionVisibility.HIDDEN;
        boolean drawFace = drawSection && face != CullVerdict.CULL;
        boolean renderEntity = drawSection;
        boolean tickEntity = true;
        CullDecision.Reason reason = CullDecision.Reason.VISIBLE;

        if (!drawSection) {
            counters.sectionSkipped();
            reason = CullDecision.Reason.SECTION_HIDDEN;
        } else if (!drawFace) {
            reason = CullDecision.Reason.FACE_COVERED;
        }

        boolean distanceKnown = !Double.isNaN(distanceBlocks) && distanceBlocks >= 0;
        if (renderEntity && advice.render() == EntitySkipAdvice.Advice.SKIP) {
            renderEntity = false;
            counters.entityRenderSkipped();
            if (reason == CullDecision.Reason.VISIBLE) {
                reason = CullDecision.Reason.ADVICE_RENDER_SKIP;
            }
        }
        if (renderEntity && distanceKnown && distanceBlocks > distance.renderLimitBlocks()) {
            renderEntity = false;
            counters.entityRenderSkipped();
            if (reason == CullDecision.Reason.VISIBLE) {
                reason = CullDecision.Reason.DISTANCE_RENDER;
            }
        }

        if (advice.tick() == EntitySkipAdvice.Advice.SKIP) {
            tickEntity = false;
            counters.entityTickSkipped();
            if (reason == CullDecision.Reason.VISIBLE) {
                reason = CullDecision.Reason.ADVICE_TICK_SKIP;
            }
        } else if (distance.tickSkippingOptedIn() && distanceKnown
                && distanceBlocks > distance.tickLimitBlocks()
                && advice.tick() != EntitySkipAdvice.Advice.DO_WORK) {
            // Opt-in distance tick skip still requires advice to not object.
            tickEntity = false;
            counters.entityTickSkipped();
            if (reason == CullDecision.Reason.VISIBLE) {
                reason = CullDecision.Reason.DISTANCE_TICK_OPT_IN;
            }
        }

        return new CullDecision(drawSection, drawFace, renderEntity, tickEntity, reason);
    }
}
