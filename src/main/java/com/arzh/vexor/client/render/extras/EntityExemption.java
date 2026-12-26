package com.arzh.vexor.client.render.extras;

/**
 * Which entities must never be hidden by occlusion/distance advice.
 * Pure flags so the platform layer only reads entity state and this
 * rule stays unit-testable. Every flag errs toward drawing: exempting
 * an entity that could have been culled costs one draw, hiding one
 * that should show is a visible bug.
 */
public final class EntityExemption {

    /**
     * @param localPlayer       the entity is the local player
     * @param glowing           outlined/glowing: visible through walls by design
     * @param customNameVisible a visible custom name implies the player cares
     * @param ridingOrCarrying  vehicle or passenger: hiding one half looks broken
     * @param invisible         vanilla already decides what to draw; do not second-guess
     * @param mustShow          caller-asserted exemption (e.g. boss-bar linked,
     *                          quest/target marker) when the platform can tell
     */
    public record Flags(boolean localPlayer, boolean glowing, boolean customNameVisible,
                        boolean ridingOrCarrying, boolean invisible, boolean mustShow) {
        public static final Flags NONE = new Flags(false, false, false, false, false, false);
    }

    private EntityExemption() {
    }

    public static boolean isExempt(Flags flags) {
        if (flags == null) {
            return true; // unknown state fails open
        }
        return flags.localPlayer() || flags.glowing() || flags.customNameVisible()
                || flags.ridingOrCarrying() || flags.invisible() || flags.mustShow();
    }
}
