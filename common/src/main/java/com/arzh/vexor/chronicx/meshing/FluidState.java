/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.3 (fluids).
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * The fluid occupying one cell, as the mesher needs to see it.
 *
 * <ul>
 *   <li>{@code kindId} distinguishes fluids: faces between two cells of the
 *       same kind are internal and culled; faces against a different kind
 *       are a real boundary and are emitted.</li>
 *   <li>{@code amount} is 1..8, where 8 is a full/source cell. Surface
 *       height derives from it (see {@link FluidMesher}).</li>
 *   <li>{@code falling} marks a falling column cell.</li>
 *   <li>{@code flowX}/{@code flowZ} give the horizontal flow direction
 *       (any finite magnitude; near-zero means still). It selects the flow
 *       sprite and rotates the top-face UVs.</li>
 *   <li>Water-like fluids are translucent and tinted; lava-like fluids are
 *       opaque and emissive. That is data here, not a hardcoded kind check.</li>
 * </ul>
 */
public final class FluidState {

    private final int kindId;
    private final int amount;
    private final boolean falling;
    private final float flowX;
    private final float flowZ;
    private final int stillSpriteId;
    private final int flowSpriteId;
    private final ModelLayer layer;
    private final boolean emissive;
    private final int tintIndex;

    private FluidState(Builder b) {
        this.kindId = b.kindId;
        this.amount = b.amount;
        this.falling = b.falling;
        this.flowX = b.flowX;
        this.flowZ = b.flowZ;
        this.stillSpriteId = b.stillSpriteId;
        this.flowSpriteId = b.flowSpriteId;
        this.layer = b.layer;
        this.emissive = b.emissive;
        this.tintIndex = b.tintIndex;
    }

    public int kindId() {
        return kindId;
    }

    public int amount() {
        return amount;
    }

    public boolean falling() {
        return falling;
    }

    public float flowX() {
        return flowX;
    }

    public float flowZ() {
        return flowZ;
    }

    public boolean isFlowing() {
        return flowX * flowX + flowZ * flowZ > 1e-6f;
    }

    public int stillSpriteId() {
        return stillSpriteId;
    }

    public int flowSpriteId() {
        return flowSpriteId;
    }

    public ModelLayer layer() {
        return layer;
    }

    public boolean emissive() {
        return emissive;
    }

    public int tintIndex() {
        return tintIndex;
    }

    public static final class Builder {
        private int kindId;
        private int amount = 8;
        private boolean falling;
        private float flowX;
        private float flowZ;
        private int stillSpriteId;
        private int flowSpriteId;
        private ModelLayer layer = ModelLayer.TRANSLUCENT;
        private boolean emissive;
        private int tintIndex = -1;

        public Builder kindId(int kindId) {
            if (kindId < 0) {
                throw new IllegalArgumentException("kindId < 0: " + kindId);
            }
            this.kindId = kindId;
            return this;
        }

        public Builder amount(int amount) {
            if (amount < 1 || amount > 8) {
                throw new IllegalArgumentException("amount out of range 1..8: " + amount);
            }
            this.amount = amount;
            return this;
        }

        public Builder falling(boolean falling) {
            this.falling = falling;
            return this;
        }

        public Builder flow(float flowX, float flowZ) {
            if (!Float.isFinite(flowX) || !Float.isFinite(flowZ)) {
                throw new IllegalArgumentException("non-finite flow");
            }
            this.flowX = flowX;
            this.flowZ = flowZ;
            return this;
        }

        public Builder sprites(int stillSpriteId, int flowSpriteId) {
            if (stillSpriteId < 0 || flowSpriteId < 0) {
                throw new IllegalArgumentException("spriteId < 0");
            }
            this.stillSpriteId = stillSpriteId;
            this.flowSpriteId = flowSpriteId;
            return this;
        }

        public Builder layer(ModelLayer layer) {
            this.layer = Objects.requireNonNull(layer, "layer");
            return this;
        }

        public Builder emissive(boolean emissive) {
            this.emissive = emissive;
            return this;
        }

        public Builder tintIndex(int tintIndex) {
            if (tintIndex < -1) {
                throw new IllegalArgumentException("tintIndex < -1: " + tintIndex);
            }
            this.tintIndex = tintIndex;
            return this;
        }

        public FluidState build() {
            return new FluidState(this);
        }
    }
}
