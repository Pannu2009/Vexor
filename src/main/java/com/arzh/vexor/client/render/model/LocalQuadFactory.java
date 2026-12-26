package com.arzh.vexor.client.render.model;

import com.arzh.vexor.client.render.core.LocalQuad;

/**
 * Converts a block-local {@link QuadDraft} into core's {@link LocalQuad},
 * translating it by the block's offset inside its section.
 *
 * <p>The offset is section-local (0..15 per axis for a 16-block section).
 * It is never a world or section origin: the section origin is applied
 * once, at draw time, per the architecture coordinate rule.
 *
 * <p>This seam exists because {@code core} is written independently of
 * this module; the integration layer supplies the factory matching core's
 * final {@code LocalQuad} shape.
 */
@FunctionalInterface
public interface LocalQuadFactory {

    LocalQuad create(QuadDraft draft, int blockOffsetX, int blockOffsetY, int blockOffsetZ);
}
