package com.arzh.vexor.culling;

/**
 * One coordinated decision across the four domains. Each boolean governs
 * only its own domain; {@code reason} names the strongest rule that fired,
 * for diagnostics.
 */
public record CullDecision(boolean drawSection, boolean drawFace,
                           boolean renderEntity, boolean tickEntity,
                           Reason reason) {

    public enum Reason {
        FAIL_OPEN,
        EXEMPT,
        SECTION_HIDDEN,
        FACE_COVERED,
        DISTANCE_RENDER,
        ADVICE_RENDER_SKIP,
        ADVICE_TICK_SKIP,
        DISTANCE_TICK_OPT_IN,
        VISIBLE
    }

    static CullDecision allWork(Reason reason) {
        return new CullDecision(true, true, true, true, reason);
    }
}
