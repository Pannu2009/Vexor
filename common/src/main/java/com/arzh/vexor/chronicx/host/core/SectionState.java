package com.arzh.vexor.chronicx.host.core;

/**
 * Lifecycle states from spec section 3.1. ABSENT and DISPOSED are represented
 * by "not in the registry" rather than a stored state, so a disposed section
 * can never be drawn by mistake.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec section 3.1.
 * Clean-room: spec only.
 */
public enum SectionState {
    /** In range and loaded, meshing not started or queued. */
    PENDING,
    /** A worker is building a mesh from a snapshot. */
    MESHING,
    /** Mesh uploaded (or uploadable) and drawable. */
    READY,
    /** Old mesh still drawable, source data changed, re-mesh queued. */
    STALE,
    /** Meshed, no drawable geometry in any layer; holds no GPU buffers. */
    EMPTY,
    /** Meshing failed; contained per spec 4.6, retried only on invalidate. */
    FAILED;

    /** True when this section can contribute correct pixels this frame. */
    public boolean drawableOrEmpty() {
        return this == READY || this == EMPTY || this == STALE;
    }

    /** True when an old mesh may be drawn while a re-mesh is outstanding. */
    public boolean hasDrawableMesh() {
        return this == READY || this == STALE;
    }
}
