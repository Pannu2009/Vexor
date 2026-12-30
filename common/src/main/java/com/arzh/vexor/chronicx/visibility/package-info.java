/**
 * ChronicX stage 2 (visibility).
 *
 * <p>Pure geometry and graph work: {@link SectionGraph} walks section
 * connectivity from the camera section, with {@link Frustum} culling,
 * and produces the ordered set of visible sections for a frame.
 *
 * <p>Boundary: no world reads, no meshing, no mesh-cache state, and no
 * GL. Input is connectivity/frustum data only; output is the
 * visible-section set that render-integration consumes as-is.
 *
 * <p>No duplicate vanilla work: culling is computed once per frame and
 * shared by every layer draw. Render-integration must not re-cull per
 * layer, and mesh-gen must not do section-level culling. While vanilla
 * is drawing and suppression is off, this stage must not become a
 * second, competing visibility pass over the same sections. See
 * {@code docs/chronicx-separation.md}.
 */
package com.arzh.vexor.chronicx.visibility;
