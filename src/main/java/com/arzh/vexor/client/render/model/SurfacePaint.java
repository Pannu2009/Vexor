package com.arzh.vexor.client.render.model;

import com.arzh.vexor.client.render.core.SurfaceKind;

import java.util.Objects;

/**
 * How one quad's surface should be treated by the renderer.
 *
 * <p>Immutable value. The packed form is a single {@code long} with a bit
 * layout chosen for this API:
 *
 * <pre>
 * bits  0..3   SurfaceKind ordinal        (at most 16 kinds)
 * bits  4..5   ShadeStyle ordinal         (4 styles, 3 used)
 * bit   6      emissive flag
 * bits  7..12  tint slot + 1              (0 = no tint, slots 0..62)
 * bits 13..20  alpha cutoff, 8-bit        (0..255 maps to 0.0..1.0)
 * bits 21..63  reserved, must be zero
 * </pre>
 *
 * Field widths come from the ranges above, not from any external format:
 * tint slots beyond 62 have no plausible use (a model rarely tints more
 * than a handful of faces), and 8 bits of alpha cutoff is finer than the
 * 1/256 steps texture alpha itself can express.
 */
public final class SurfacePaint {

    /** How light/shade is applied to the surface. */
    public enum ShadeStyle {
        /** Per-vertex light as supplied, no directional shading. */
        PLAIN,
        /** Directional shading from the face normal. */
        DIRECTIONAL,
        /** No lightmap at all; full bright regardless of emissive flag. */
        UNLIT
    }

    /** Tint slot value meaning "this surface is not tinted". */
    public static final int NO_TINT = -1;

    private static final int KIND_BITS = 4;
    private static final int SHADE_SHIFT = KIND_BITS;
    private static final int EMISSIVE_SHIFT = SHADE_SHIFT + 2;
    private static final int TINT_SHIFT = EMISSIVE_SHIFT + 1;
    private static final int TINT_BITS = 6;
    private static final int ALPHA_SHIFT = TINT_SHIFT + TINT_BITS;
    private static final int ALPHA_BITS = 8;

    /** Largest tint slot that fits the packed form (stored as slot + 1). */
    public static final int MAX_TINT_SLOT = (1 << TINT_BITS) - 2;

    private final SurfaceKind kind;
    private final ShadeStyle shade;
    private final boolean emissive;
    private final int tintSlot;
    private final float alphaCutoff;

    private SurfacePaint(SurfaceKind kind, ShadeStyle shade, boolean emissive,
                         int tintSlot, float alphaCutoff) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.shade = Objects.requireNonNull(shade, "shade");
        if (tintSlot < NO_TINT || tintSlot > MAX_TINT_SLOT) {
            throw new IllegalArgumentException(
                    "tintSlot must be NO_TINT or 0.." + MAX_TINT_SLOT + ": " + tintSlot);
        }
        if (!Float.isFinite(alphaCutoff) || alphaCutoff < 0.0f || alphaCutoff > 1.0f) {
            throw new IllegalArgumentException("alphaCutoff must be in 0..1: " + alphaCutoff);
        }
        this.emissive = emissive;
        this.tintSlot = tintSlot;
        this.alphaCutoff = alphaCutoff;
    }

    /** A plain paint of the given kind: directional shade, no tint, no cutoff. */
    public static SurfacePaint of(SurfaceKind kind) {
        return new SurfacePaint(kind, ShadeStyle.DIRECTIONAL, false, NO_TINT, 0.0f);
    }

    public SurfacePaint withShade(ShadeStyle newShade) {
        return new SurfacePaint(kind, newShade, emissive, tintSlot, alphaCutoff);
    }

    public SurfacePaint withEmissive(boolean newEmissive) {
        return new SurfacePaint(kind, shade, newEmissive, tintSlot, alphaCutoff);
    }

    public SurfacePaint withTintSlot(int newTintSlot) {
        return new SurfacePaint(kind, shade, emissive, newTintSlot, alphaCutoff);
    }

    public SurfacePaint withAlphaCutoff(float newAlphaCutoff) {
        return new SurfacePaint(kind, shade, emissive, tintSlot, newAlphaCutoff);
    }

    public SurfaceKind kind() {
        return kind;
    }

    public ShadeStyle shade() {
        return shade;
    }

    public boolean selfLit() {
        return emissive;
    }

    public int tintSlot() {
        return tintSlot;
    }

    public float alphaCutoff() {
        return alphaCutoff;
    }

    /** Packs this paint into the bit layout documented on the class. */
    public long packToLong() {
        int kindOrdinal = kind.ordinal();
        if (kindOrdinal >= (1 << KIND_BITS)) {
            throw new IllegalStateException(
                    "SurfaceKind has more than " + (1 << KIND_BITS) + " constants; widen KIND_BITS");
        }
        long packed = kindOrdinal;
        packed |= (long) shade.ordinal() << SHADE_SHIFT;
        if (emissive) {
            packed |= 1L << EMISSIVE_SHIFT;
        }
        packed |= (long) (tintSlot + 1) << TINT_SHIFT;
        packed |= (long) Math.round(alphaCutoff * ((1 << ALPHA_BITS) - 1)) << ALPHA_SHIFT;
        return packed;
    }

    /** Inverse of {@link #packToLong()}. Reserved bits must be zero. */
    public static SurfacePaint unpack(long packed) {
        long knownMask = (1L << (ALPHA_SHIFT + ALPHA_BITS)) - 1;
        if ((packed & ~knownMask) != 0) {
            throw new IllegalArgumentException("reserved paint bits set: " + packed);
        }
        int kindOrdinal = (int) (packed & ((1 << KIND_BITS) - 1));
        SurfaceKind[] kinds = SurfaceKind.values();
        if (kindOrdinal >= kinds.length) {
            throw new IllegalArgumentException("unknown SurfaceKind ordinal: " + kindOrdinal);
        }
        int shadeOrdinal = (int) ((packed >>> SHADE_SHIFT) & 0b11);
        ShadeStyle[] shades = ShadeStyle.values();
        if (shadeOrdinal >= shades.length) {
            throw new IllegalArgumentException("unknown ShadeStyle ordinal: " + shadeOrdinal);
        }
        boolean emissive = ((packed >>> EMISSIVE_SHIFT) & 1L) != 0;
        int tintSlot = (int) ((packed >>> TINT_SHIFT) & ((1 << TINT_BITS) - 1)) - 1;
        int alphaSteps = (int) ((packed >>> ALPHA_SHIFT) & ((1 << ALPHA_BITS) - 1));
        float alphaCutoff = alphaSteps / (float) ((1 << ALPHA_BITS) - 1);
        return new SurfacePaint(kinds[kindOrdinal], shades[shadeOrdinal],
                emissive, tintSlot, alphaCutoff);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SurfacePaint that)) {
            return false;
        }
        return kind == that.kind && shade == that.shade && emissive == that.emissive
                && tintSlot == that.tintSlot
                && Float.compare(alphaCutoff, that.alphaCutoff) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, shade, emissive, tintSlot, alphaCutoff);
    }

    @Override
    public String toString() {
        return "SurfacePaint[kind=" + kind + ", shade=" + shade + ", emissive=" + emissive
                + ", tintSlot=" + tintSlot + ", alphaCutoff=" + alphaCutoff + "]";
    }
}
