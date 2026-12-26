package com.arzh.vexor.feature.skips;

/**
 * Pure predicates for the small provably-no-op skips. Each returns true only
 * when skipping cannot change observable behaviour.
 */
public final class SkipLogic {
    private SkipLogic() {}

    /**
     * Vanilla lerps the FOV modifier toward 1.0 by the FOV-effect scale, so a
     * scale of exactly 0 already yields exactly 1.0; returning 1.0 early is
     * identical, just cheaper.
     */
    public static boolean fovEffectIsOff(double fovEffectScale) {
        return fovEffectScale == 0.0;
    }

    /** A null particle has nothing to spawn; adding it can only crash. */
    public static boolean particleIsEmpty(Object particle) {
        return particle == null;
    }
}
