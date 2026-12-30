/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * One-call section meshing: baked models plus fluids, merged by layer.
 * This is the entry point a host binding calls per section snapshot; the
 * two sub-meshers stay usable on their own.
 */
public final class SectionModelMesher {

    private final ModelMesher models = new ModelMesher();
    private final FluidMesher fluids = new FluidMesher();

    public LayeredMeshResult mesh(CellView view, TintSource tints, boolean smoothLighting) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(tints, "tints");
        return LayeredMeshResult.merge(
                models.mesh(view, tints, smoothLighting),
                fluids.mesh(view, tints, smoothLighting));
    }
}
