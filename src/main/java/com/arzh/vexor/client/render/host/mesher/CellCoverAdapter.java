package com.arzh.vexor.client.render.host.mesher;

import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.culling.CoverKind;
import com.arzh.vexor.culling.FaceCoverMask;
import com.arzh.vexor.culling.NeighbourCover;

/**
 * Translates snapshot cells into the culling module's face vocabulary
 * ({@link CoverKind} / {@link NeighbourCover}). This is the producer the
 * face judge was missing: before this adapter nothing turned a
 * {@link CellView} into a {@link NeighbourCover}, so the mesher carried
 * its own private copy of the culling rule.
 *
 * <p>Mapping (neighbour side), chosen so the judge's verdict matches the
 * mesher's previous inline rule, with every doubt resolving to DRAW:
 * <ul>
 *   <li>{@code AIR} / {@code FLUID} -&gt; {@code EMPTY}, no cover. Fluid
 *       does not occlude a solid face (fluid surfaces are meshed
 *       elsewhere); it is known-empty for this face, not unknown.</li>
 *   <li>{@code FULL_OPAQUE} full cube -&gt; {@code OPAQUE} + {@code FULL}
 *       mask: hides the shared face.</li>
 *   <li>{@code TRANSLUCENT} full cube -&gt; {@code TRANSLUCENT} +
 *       {@code FULL} mask + material = {@code stateId}: hides only the
 *       identical-material internal face. {@code stateId == 0} claims no
 *       identity in the judge, so such a face draws (fail-open; the old
 *       inline rule culled 0-against-0 — the one deliberate behaviour
 *       change, and it only ever draws an extra face).</li>
 *   <li>{@code CUTOUT} (any shape) -&gt; {@code TRANSLUCENT} cover with
 *       material 0, which never matches: alpha-tested holes can reveal
 *       the face behind, so cutout never hides a neighbour, including
 *       leaves against leaves.</li>
 *   <li>Any non-full-cube opaque/translucent cell -&gt; its kind with
 *       {@code NONE} mask. {@link CellView} carries no shape, so partial
 *       coverage is under-claimed to zero rather than guessed: a slab
 *       still does not hide the face behind it. When the snapshot learns
 *       per-face shapes, producers pass the real mask to
 *       {@link #neighbourCover(CellView, FaceCoverMask)} and partial
 *       shapes that genuinely fill a face start culling with no judge
 *       change.</li>
 *   <li>{@code null} neighbour (lookup failed) -&gt;
 *       {@link NeighbourCover#unknown()}: draw.</li>
 * </ul>
 *
 * <p>Self side: only translucency matters to the judge, so
 * {@code TRANSLUCENT} maps to {@code TRANSLUCENT} with material
 * {@code stateId}, {@code FULL_OPAQUE} to {@code OPAQUE}, and everything
 * else (cutout, fluid, air, null) to {@code UNKNOWN} — "not translucent",
 * which can only make the judge draw more, never cull more. An opaque
 * neighbour still hides a cutout block's face, as before, because the
 * judge's opaque rule does not consult the self kind.
 *
 * <p>Stateless and thread-safe.
 */
public final class CellCoverAdapter {

    private CellCoverAdapter() {
    }

    /** Judge-facing kind of the block owning the face. */
    public static CoverKind selfKind(CellView cell) {
        if (cell == null) {
            return CoverKind.UNKNOWN;
        }
        return switch (cell.kind()) {
            case FULL_OPAQUE -> CoverKind.OPAQUE;
            case TRANSLUCENT -> CoverKind.TRANSLUCENT;
            case CUTOUT, FLUID, AIR -> CoverKind.UNKNOWN;
        };
    }

    /** Material identity of the owning block; 0 = none claimed. */
    public static int selfMaterial(CellView cell) {
        if (cell == null || cell.kind() != CellKind.TRANSLUCENT) {
            return 0;
        }
        return cell.stateId();
    }

    /** Cover presented by {@code neighbour}, shape derived from fullCube. */
    public static NeighbourCover neighbourCover(CellView neighbour) {
        return neighbourCover(neighbour, null);
    }

    /**
     * Cover presented by {@code neighbour}.
     *
     * @param suppliedMask coverage of the shared face as seen from the
     *                     owning block's side, rounded DOWN to whole
     *                     quarter-face cells, or {@code null} to derive
     *                     it from {@code fullCube} (full cube = FULL,
     *                     anything else = NONE). A supplied mask is
     *                     honoured for opaque/translucent/cutout cells
     *                     even when {@code fullCube} is false (a shape
     *                     can fill one face without filling the cube);
     *                     it is ignored for air/fluid, which cover
     *                     nothing by definition here. Over-claiming a
     *                     mask hides visible geometry — when in doubt,
     *                     pass {@code null}.
     */
    public static NeighbourCover neighbourCover(CellView neighbour,
                                                FaceCoverMask suppliedMask) {
        if (neighbour == null) {
            return NeighbourCover.unknown();
        }
        FaceCoverMask mask = suppliedMask != null ? suppliedMask
                : neighbour.fullCube() ? FaceCoverMask.FULL : FaceCoverMask.NONE;
        return switch (neighbour.kind()) {
            case AIR, FLUID -> NeighbourCover.empty();
            case FULL_OPAQUE -> new NeighbourCover(CoverKind.OPAQUE, mask,
                    neighbour.stateId());
            case TRANSLUCENT -> new NeighbourCover(CoverKind.TRANSLUCENT, mask,
                    neighbour.stateId());
            // Material 0 never matches: cutout hides nothing, ever.
            case CUTOUT -> new NeighbourCover(CoverKind.TRANSLUCENT, mask, 0);
        };
    }
}
