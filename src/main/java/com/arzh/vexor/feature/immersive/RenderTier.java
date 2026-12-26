/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

/**
 * How much rendering work a subject should get this frame.
 * The integrator maps tiers to renderer features it actually supports
 * (animation updates, nameplates, shadows, decorative layers); a tier is
 * a budget hint, not a promise that any particular feature exists.
 */
public enum RenderTier {
    /** Everything, every frame. */
    FULL,
    /** Model + animation; optional extras (nameplate detail, shadow) may drop. */
    REDUCED,
    /** Static/cheap representation; animation updates at the tick interval. */
    MINIMAL,
    /** Do not draw. Only ever assigned to particles/ambient decor or invisible subjects. */
    SKIP
}
