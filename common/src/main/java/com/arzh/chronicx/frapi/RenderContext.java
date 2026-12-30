package com.arzh.chronicx.frapi;

/**
 * Where a mesh is being built: section coordinates plus whether this is
 * the translucent pass. Passed to renderer plugins so they can size or
 * route their sink; carries no live world reference (spec section 3.3:
 * workers mesh from snapshots, never live state).
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own value type from the spec.
 */
public final class RenderContext {

    private final int sectionX;
    private final int sectionY;
    private final int sectionZ;
    private final boolean translucentPass;

    public RenderContext(int sectionX, int sectionY, int sectionZ, boolean translucentPass) {
        this.sectionX = sectionX;
        this.sectionY = sectionY;
        this.sectionZ = sectionZ;
        this.translucentPass = translucentPass;
    }

    public int sectionX() { return sectionX; }
    public int sectionY() { return sectionY; }
    public int sectionZ() { return sectionZ; }
    public boolean translucentPass() { return translucentPass; }

    @Override
    public String toString() {
        return "RenderContext{section=" + sectionX + "," + sectionY + "," + sectionZ
                + ", translucentPass=" + translucentPass + '}';
    }
}
