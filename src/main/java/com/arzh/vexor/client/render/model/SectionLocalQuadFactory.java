package com.arzh.vexor.client.render.model;

import com.arzh.vexor.client.render.core.LocalQuad;

/**
 * Default {@link LocalQuadFactory}: translates block-local draft positions
 * by the block's offset inside its section, producing section-local
 * coordinates (0..16 across the section, plus model overhang).
 *
 * <p>The block offset is not a section origin and no world coordinate is
 * involved; the section origin is applied once at draw time. Only
 * positions and surface kind cross into {@link LocalQuad} — UV, colour,
 * light, normal, and the rest of the paint travel with the draft, which
 * bake keeps alongside.
 */
public final class SectionLocalQuadFactory implements LocalQuadFactory {

    public static final SectionLocalQuadFactory INSTANCE = new SectionLocalQuadFactory();

    public SectionLocalQuadFactory() {
    }

    @Override
    public LocalQuad create(QuadDraft draft, int blockOffsetX, int blockOffsetY, int blockOffsetZ) {
        float[] positions = new float[QuadView.CORNERS * 3];
        for (int corner = 0; corner < QuadView.CORNERS; corner++) {
            positions[corner * 3] = draft.x(corner) + blockOffsetX;
            positions[corner * 3 + 1] = draft.y(corner) + blockOffsetY;
            positions[corner * 3 + 2] = draft.z(corner) + blockOffsetZ;
        }
        return new LocalQuad(positions, draft.paint().kind());
    }
}
