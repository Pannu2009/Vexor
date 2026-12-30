package com.arzh.vexor.chronicx.host.core;

/**
 * How ChronicX relates to the vanilla terrain renderer this session.
 *
 * <p>Author: ChronicX Phase 2 lane A (host binding + mixins), 2026-12-28.
 * Spec: ChronicX-SPEC.md sections 3, 5.4, 10.2. Written from the spec and
 * public NeoForge/Minecraft API documentation only; no Sodium or Vexor
 * client/render implementation was opened or copied.
 */
public enum HostMode {
    /** ChronicX does nothing at all. Vanilla renders everything. */
    OFF,
    /**
     * ChronicX tracks sections, snapshots and (once later lanes land) meshes,
     * but vanilla still draws the terrain. No double draw, no holes: this is
     * the only mode enabled by default and the mode used for parity checks.
     */
    OBSERVE,
    /**
     * ChronicX draws terrain itself and vanilla section-layer draws are
     * cancelled per layer. Only entered through {@link SuppressionPolicy}
     * when coverage and stability gates pass; any gate failure falls back
     * to vanilla for that frame instead of drawing a partial world.
     */
    SUPPRESS
}
