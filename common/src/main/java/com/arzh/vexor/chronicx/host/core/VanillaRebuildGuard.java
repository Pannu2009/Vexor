package com.arzh.vexor.chronicx.host.core;

/**
 * Pure decision for skipping a vanilla section rebuild because ChronicX
 * already owns that section's pixels (duplicate-vanilla elimination).
 *
 * <p>Skip only while suppression is actually engaged this frame (the draw
 * bridge's verdict, not merely SUPPRESS mode) and the section is READY or
 * EMPTY. STALE is deliberately not skipped: its source changed, so letting
 * vanilla rebuild that one section keeps the fallback fresh at the cost of
 * one duplicate rebuild per edit. PENDING/MESHING/FAILED/absent never skip:
 * vanilla is the only correct picture for them.
 *
 * <p>Seam note for the platform adapter: the per-section hooks available
 * with signatures already proven in this tree are
 * {@code LevelRenderer.setSectionDirty(int,int,int,boolean)} and
 * {@code setSectionDirtyWithNeighbors(int,int,int)} (cancelling the dirty
 * mark means {@code compileSections} never schedules the rebuild), plus a
 * whole-{@code compileSections(Camera)} skip gated on
 * {@link #shouldSkipCompileAll}. The finer dispatcher seam
 * ({@code SectionRenderDispatcher.rebuildSectionAsync/Sync}) would also
 * cover the initial compile of a section entering the grid at partial
 * coverage, but its parameter types are not referenced anywhere in this
 * tree, so it is not hooked until those signatures are verified against
 * the 1.21.1 mappings; wiring it later only needs
 * {@link #shouldSkip(boolean, SectionState)} with the section origin.
 *
 * <p>Recovery contract: a section whose dirty mark was cancelled is stale
 * in vanilla. The adapter must remember skipped sections and re-dirty them
 * the first frame suppression is no longer engaged, otherwise the vanilla
 * fallback would draw pre-edit geometry. Sections skipped only via the
 * whole-compile gate need no such tracking: their dirty flags were never
 * cleared, so vanilla compiles them as soon as the gate opens.
 *
 * <p>Own code, 2026-12-30.
 */
public final class VanillaRebuildGuard {

    private VanillaRebuildGuard() {
    }

    /** Skip one section's vanilla rebuild this frame. */
    public static boolean shouldSkip(boolean suppressing, SectionState state) {
        return suppressing && (state == SectionState.READY || state == SectionState.EMPTY);
    }

    /**
     * Skip the whole vanilla compile pass: only when suppression is engaged
     * and every section in the full visible set is ready-or-empty, which is
     * the per-section rule applied to the entire pass at once.
     */
    public static boolean shouldSkipCompileAll(boolean suppressing, double fullCoverage) {
        return suppressing && fullCoverage >= 1.0;
    }
}
