package com.arzh.chronicx.frapi;

import java.util.Objects;

/**
 * Immutable description of how a quad is shaded: blend layer, emissive,
 * diffuse (directional) shading, and which tint index colours it.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own value type from ChronicX-SPEC.md sections 4.4-4.5 and
 * 5.4. A future adapter translates public Fabric Renderer API material
 * properties into this type (see SPEC.md); no Fabric API code is copied.
 */
public final class MaterialSpec {

    /** Tint index meaning "no biome/fixed tint; vertex colour only". */
    public static final int NO_TINT = -1;

    public static final MaterialSpec DEFAULT = new Builder().build();
    public static final MaterialSpec CUTOUT =
            new Builder().blendMode(BlendMode.CUTOUT).build();
    public static final MaterialSpec TRANSLUCENT =
            new Builder().blendMode(BlendMode.TRANSLUCENT).build();

    private final BlendMode blendMode;
    private final boolean emissive;
    private final boolean diffuseShade;
    private final int tintIndex;

    private MaterialSpec(Builder b) {
        this.blendMode = Objects.requireNonNull(b.blendMode, "blendMode");
        this.emissive = b.emissive;
        this.diffuseShade = b.diffuseShade;
        if (b.tintIndex < NO_TINT) {
            throw new IllegalArgumentException("tintIndex must be >= -1, got " + b.tintIndex);
        }
        this.tintIndex = b.tintIndex;
    }

    public BlendMode blendMode() { return blendMode; }

    /** Emissive quads are full-bright: block/sky light does not darken them. */
    public boolean emissive() { return emissive; }

    /** Diffuse shading applies the per-face directional brightness factor. */
    public boolean diffuseShade() { return diffuseShade; }

    public int tintIndex() { return tintIndex; }
    public boolean hasTint() { return tintIndex != NO_TINT; }

    public Builder toBuilder() {
        Builder b = new Builder();
        b.blendMode = blendMode;
        b.emissive = emissive;
        b.diffuseShade = diffuseShade;
        b.tintIndex = tintIndex;
        return b;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MaterialSpec)) return false;
        MaterialSpec m = (MaterialSpec) o;
        return blendMode == m.blendMode && emissive == m.emissive
                && diffuseShade == m.diffuseShade && tintIndex == m.tintIndex;
    }

    @Override
    public int hashCode() {
        return Objects.hash(blendMode, emissive, diffuseShade, tintIndex);
    }

    @Override
    public String toString() {
        return "MaterialSpec{" + blendMode + ", emissive=" + emissive
                + ", diffuseShade=" + diffuseShade + ", tintIndex=" + tintIndex + '}';
    }

    public static final class Builder {
        private BlendMode blendMode = BlendMode.DEFAULT;
        private boolean emissive = false;
        private boolean diffuseShade = true;
        private int tintIndex = NO_TINT;

        public Builder blendMode(BlendMode v) { this.blendMode = v; return this; }
        public Builder emissive(boolean v) { this.emissive = v; return this; }
        public Builder diffuseShade(boolean v) { this.diffuseShade = v; return this; }
        public Builder tintIndex(int v) { this.tintIndex = v; return this; }
        public MaterialSpec build() { return new MaterialSpec(this); }
    }
}
