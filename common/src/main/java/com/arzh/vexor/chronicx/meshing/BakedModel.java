/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.3.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The baked quads for one block state: an immutable list of
 * {@link BakedQuad}. A block with no baked model (for example one drawn by
 * a block-entity renderer) is represented by a null model in the cell view,
 * or by {@link #EMPTY}; both emit no terrain geometry.
 */
public final class BakedModel {

    public static final BakedModel EMPTY = new BakedModel(Collections.<BakedQuad>emptyList());

    private final List<BakedQuad> quads;

    private BakedModel(List<BakedQuad> quads) {
        this.quads = Collections.unmodifiableList(new ArrayList<BakedQuad>(quads));
    }

    public List<BakedQuad> quads() {
        return quads;
    }

    public boolean isEmpty() {
        return quads.isEmpty();
    }

    public static BakedModel of(BakedQuad... quads) {
        Objects.requireNonNull(quads, "quads");
        for (BakedQuad q : quads) {
            Objects.requireNonNull(q, "quad");
        }
        return new BakedModel(Arrays.asList(quads));
    }

    /**
     * A plain full cube: six faces, one sprite, one layer, optional tint
     * index applied to every face. Handy for tests and simple blocks; real
     * models come from the host's model baker.
     */
    public static BakedModel cube(int spriteId, ModelLayer layer, int tintIndex) {
        List<BakedQuad> quads = new ArrayList<BakedQuad>();
        for (Direction d : Direction.values()) {
            quads.add(new BakedQuad.Builder()
                    .cubeFace(d)
                    .spriteId(spriteId)
                    .layer(layer)
                    .tintIndex(tintIndex)
                    .build());
        }
        return new BakedModel(quads);
    }

    public static final class Builder {
        private final List<BakedQuad> quads = new ArrayList<BakedQuad>();

        public Builder add(BakedQuad quad) {
            quads.add(Objects.requireNonNull(quad, "quad"));
            return this;
        }

        public BakedModel build() {
            return new BakedModel(quads);
        }
    }
}
