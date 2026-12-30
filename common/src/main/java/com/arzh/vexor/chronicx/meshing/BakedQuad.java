/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.3-4.5.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * One authored quad of a baked block model, in block-local coordinates
 * (0..1 across the block; values slightly outside are allowed for models
 * that overhang, but must be finite).
 *
 * <p>Corner order: counter-clockwise viewed from outside, triangulated as
 * (0,1,2) and (0,2,3) unless the mesher flips the diagonal for ambient
 * occlusion. For a quad with a {@link #cullDirection()} or
 * {@link #normalDirection()}, corners are expected in the same order as
 * {@link Direction#corner(int, int, int, int)} for that direction, so
 * per-vertex lighting lines up with the right corner of the face.
 *
 * <p>A quad with a cull direction is dropped when the neighbour cell in
 * that direction fully occludes it. A quad without one is always emitted
 * (cross-shaped plants, inset panels, and similar).
 */
public final class BakedQuad {

    private final float[] positions; // 4 * 3, block-local
    private final float[] uvs;       // 4 * 2, sprite-local 0..1
    private final int spriteId;
    private final int tintIndex;     // -1 = no tint
    private final Direction cullDirection;   // nullable
    private final Direction normalDirection; // nullable
    private final boolean shade;
    private final boolean emissive;
    private final ModelLayer layer;

    private BakedQuad(Builder b) {
        this.positions = b.positions.clone();
        this.uvs = b.uvs.clone();
        this.spriteId = b.spriteId;
        this.tintIndex = b.tintIndex;
        this.cullDirection = b.cullDirection;
        this.normalDirection = b.normalDirection;
        this.shade = b.shade;
        this.emissive = b.emissive;
        this.layer = b.layer;
    }

    public float position(int vertex, int axis) {
        return positions[vertex * 3 + axis];
    }

    public float u(int vertex) {
        return uvs[vertex * 2];
    }

    public float v(int vertex) {
        return uvs[vertex * 2 + 1];
    }

    public float[] positions() {
        return positions.clone();
    }

    public float[] uvs() {
        return uvs.clone();
    }

    public int spriteId() {
        return spriteId;
    }

    public int tintIndex() {
        return tintIndex;
    }

    public Direction cullDirection() {
        return cullDirection;
    }

    /** Authored facing for lighting; may be null (mesher derives it). */
    public Direction normalDirection() {
        return normalDirection;
    }

    /** Whether directional face shading applies to this quad. */
    public boolean shade() {
        return shade;
    }

    /** Emissive quads are baked full-bright and ignore light and AO. */
    public boolean emissive() {
        return emissive;
    }

    public ModelLayer layer() {
        return layer;
    }

    public static final class Builder {
        private float[] positions;
        private float[] uvs;
        private int spriteId;
        private int tintIndex = -1;
        private Direction cullDirection;
        private Direction normalDirection;
        private boolean shade = true;
        private boolean emissive;
        private ModelLayer layer = ModelLayer.OPAQUE;

        /** 12 floats: four xyz corners, block-local. */
        public Builder positions(float[] positions) {
            Objects.requireNonNull(positions, "positions");
            if (positions.length != 12) {
                throw new IllegalArgumentException("positions must hold 4*3 floats");
            }
            for (float f : positions) {
                if (!Float.isFinite(f)) {
                    throw new IllegalArgumentException("non-finite position: " + f);
                }
            }
            this.positions = positions.clone();
            return this;
        }

        /** 8 floats: four uv corners, sprite-local. */
        public Builder uvs(float[] uvs) {
            Objects.requireNonNull(uvs, "uvs");
            if (uvs.length != 8) {
                throw new IllegalArgumentException("uvs must hold 4*2 floats");
            }
            for (float f : uvs) {
                if (!Float.isFinite(f)) {
                    throw new IllegalArgumentException("non-finite uv: " + f);
                }
            }
            this.uvs = uvs.clone();
            return this;
        }

        /**
         * Convenience: a full unit-cube face in {@code direction}, with
         * full-sprite UVs, culled and lit as that direction. This is the
         * common case for plain cube blocks.
         */
        public Builder cubeFace(Direction direction) {
            Objects.requireNonNull(direction, "direction");
            float[] pos = new float[12];
            for (int i = 0; i < 4; i++) {
                int[] c = direction.corner(0, 0, 0, i);
                pos[i * 3] = c[0];
                pos[i * 3 + 1] = c[1];
                pos[i * 3 + 2] = c[2];
            }
            positions(pos);
            uvs(new float[] {0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f});
            this.cullDirection = direction;
            this.normalDirection = direction;
            return this;
        }

        public Builder spriteId(int spriteId) {
            if (spriteId < 0) {
                throw new IllegalArgumentException("spriteId < 0: " + spriteId);
            }
            this.spriteId = spriteId;
            return this;
        }

        public Builder tintIndex(int tintIndex) {
            if (tintIndex < -1) {
                throw new IllegalArgumentException("tintIndex < -1: " + tintIndex);
            }
            this.tintIndex = tintIndex;
            return this;
        }

        public Builder cullDirection(Direction cullDirection) {
            this.cullDirection = cullDirection;
            return this;
        }

        public Builder normalDirection(Direction normalDirection) {
            this.normalDirection = normalDirection;
            return this;
        }

        public Builder shade(boolean shade) {
            this.shade = shade;
            return this;
        }

        public Builder emissive(boolean emissive) {
            this.emissive = emissive;
            return this;
        }

        public Builder layer(ModelLayer layer) {
            this.layer = Objects.requireNonNull(layer, "layer");
            return this;
        }

        public BakedQuad build() {
            if (positions == null || uvs == null) {
                throw new IllegalStateException("positions and uvs are required");
            }
            return new BakedQuad(this);
        }
    }
}
