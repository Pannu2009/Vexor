package com.arzh.vexor.chronicx.host.core;

/**
 * Terrain draw layers, in vanilla draw order (spec section 5.4).
 * The NeoForge adapter maps vanilla render types onto these by identity;
 * an unmapped (modded) render type is never suppressed, it stays vanilla.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 5.4, 6.
 * Clean-room: spec + public API docs only.
 */
public enum TerrainLayer {
    OPAQUE(false, true),
    CUTOUT_MIPPED(false, true),
    CUTOUT(false, true),
    TRANSLUCENT(true, false),
    TRIPWIRE(true, false);

    private final boolean blended;
    private final boolean depthWrite;

    TerrainLayer(boolean blended, boolean depthWrite) {
        this.blended = blended;
        this.depthWrite = depthWrite;
    }

    /** True when blending is on and back-to-front order matters (spec 6). */
    public boolean blended() {
        return blended;
    }

    public boolean depthWrite() {
        return depthWrite;
    }

    /** Layers drawn in the first terrain group, before entities. */
    public boolean isEarlyGroup() {
        return this == OPAQUE || this == CUTOUT_MIPPED || this == CUTOUT;
    }
}
