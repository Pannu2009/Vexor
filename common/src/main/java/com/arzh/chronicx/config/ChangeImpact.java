package com.arzh.chronicx.config;

import java.util.EnumSet;

/**
 * What must happen when the config changes from one value to another.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Implements ChronicX-SPEC.md section 9: worker count, culling and sorting
 * changes take effect live without a world reload; anything that alters
 * mesh contents (smooth lighting, leaves) triggers a full re-mesh.
 * Clean-room: written from the spec only.
 */
public final class ChangeImpact {

    public enum Effect {
        /** Takes effect on the next frame; no other work needed. */
        APPLY_LIVE,
        /** Worker pool must be resized/restarted. */
        RESTART_WORKERS,
        /** Translucent geometry must be re-ordered for the new quality. */
        RESORT_TRANSLUCENT,
        /** All loaded sections must be re-meshed (mesh contents change). */
        REMESH_ALL
    }

    private ChangeImpact() { }

    /** Effects required to move from {@code oldConfig} to {@code newConfig}. Empty if equal. */
    public static EnumSet<Effect> between(ChronicConfig oldConfig, ChronicConfig newConfig) {
        EnumSet<Effect> effects = EnumSet.noneOf(Effect.class);
        if (oldConfig.equals(newConfig)) {
            return effects;
        }
        if (oldConfig.workerThreads() != newConfig.workerThreads()) {
            effects.add(Effect.RESTART_WORKERS);
        }
        if (oldConfig.occlusionCulling() != newConfig.occlusionCulling()
                || oldConfig.uploadBudgetMs() != newConfig.uploadBudgetMs()
                || oldConfig.chunkUpdateSpeed() != newConfig.chunkUpdateSpeed()
                || oldConfig.debugOverlay() != newConfig.debugOverlay()) {
            effects.add(Effect.APPLY_LIVE);
        }
        if (oldConfig.translucentSorting() != newConfig.translucentSorting()) {
            effects.add(Effect.APPLY_LIVE);
            effects.add(Effect.RESORT_TRANSLUCENT);
        }
        if (oldConfig.smoothLightingMode() != newConfig.smoothLightingMode()
                || oldConfig.leavesMode() != newConfig.leavesMode()) {
            effects.add(Effect.REMESH_ALL);
        }
        return effects;
    }
}
