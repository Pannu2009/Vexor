package com.arzh.vexor.client.render.host.mesher;

import com.arzh.vexor.client.render.model.SurfacePaint;

import java.util.Arrays;
import java.util.Objects;

/**
 * One meshed block face with everything the draw side needs attached:
 * geometry, texture coordinates, per-corner colour, per-corner light and
 * the surface paint travel together in a single value.
 *
 * <p>This type exists to close a lossy seam: a geometry-only quad forces
 * the consumer to re-derive (or silently drop) UVs, tint, light and paint.
 * Here nothing is dropped — what the mesher computed is what the adapter
 * encodes.
 *
 * <p>Coordinate rule: positions are SECTION-LOCAL, each component in
 * {@code 0..16}. A section origin is never added here; the origin is
 * applied exactly once, later, by the draw side's section transform. The
 * constructor rejects coordinates outside {@code 0..16}, which is what
 * catches the classic bug of baking world/section coordinates into mesh
 * geometry (values explode far from the world origin).
 *
 * <p>Layout, per corner {@code i} in {@code 0..3} (corners in winding
 * order, counter-clockwise seen from outside the face, so triangles
 * {@code (0,1,2)} and {@code (0,2,3)} face outward):
 * <ul>
 *   <li>{@code positions[3i], positions[3i+1], positions[3i+2]} — x, y, z</li>
 *   <li>{@code uvs[2i], uvs[2i+1]} — u, v. The mesher emits the full
 *       {@code 0..1} face; mapping that unit square into a texture atlas
 *       is the adapter's job, not the mesher's.</li>
 *   <li>{@code argb[i]} — packed ARGB corner colour (alpha in the top
 *       byte), tint already applied by the mesher.</li>
 *   <li>{@code light[i]} — packed light, {@code block | (sky << 8)},
 *       each level {@code 0..15}. Same packing as
 *       {@code model.QuadDraft}.</li>
 * </ul>
 *
 * <p>{@code faceDirection} is {@code 0=-X, 1=+X, 2=-Y, 3=+Y, 4=-Z, 5=+Z},
 * matching the face numbering already used by {@code core.SectionAddress}.
 *
 * <p>Immutable: arrays are copied on construction and on every accessor
 * call, so a quad can be shared across threads. Equality is by value,
 * including array contents.
 */
public record PaintedQuad(
        float[] positions,
        float[] uvs,
        int[] argb,
        int[] light,
        SurfacePaint paint,
        int faceDirection) {

    public static final int FACE_NEG_X = 0;
    public static final int FACE_POS_X = 1;
    public static final int FACE_NEG_Y = 2;
    public static final int FACE_POS_Y = 3;
    public static final int FACE_NEG_Z = 4;
    public static final int FACE_POS_Z = 5;

    /** Section edge length; section-local coordinates span {@code 0..16}. */
    public static final float SECTION_EDGE = 16.0f;

    private static final int CORNERS = 4;
    /** Bits a packed light value may use: block nibble low, sky nibble at 8. */
    private static final int LIGHT_MASK = 0x0F | (0x0F << 8);

    public PaintedQuad {
        Objects.requireNonNull(positions, "positions");
        Objects.requireNonNull(uvs, "uvs");
        Objects.requireNonNull(argb, "argb");
        Objects.requireNonNull(light, "light");
        Objects.requireNonNull(paint, "paint");
        if (positions.length != CORNERS * 3) {
            throw new IllegalArgumentException(
                    "positions must hold " + (CORNERS * 3) + " floats, got " + positions.length);
        }
        if (uvs.length != CORNERS * 2) {
            throw new IllegalArgumentException(
                    "uvs must hold " + (CORNERS * 2) + " floats, got " + uvs.length);
        }
        if (argb.length != CORNERS) {
            throw new IllegalArgumentException(
                    "argb must hold " + CORNERS + " colours, got " + argb.length);
        }
        if (light.length != CORNERS) {
            throw new IllegalArgumentException(
                    "light must hold " + CORNERS + " packed values, got " + light.length);
        }
        for (float v : positions) {
            if (!Float.isFinite(v) || v < 0.0f || v > SECTION_EDGE) {
                throw new IllegalArgumentException(
                        "vertex coordinate " + v + " outside section-local range [0, "
                                + SECTION_EDGE + "] — section origin probably baked into mesh space");
            }
        }
        for (float v : uvs) {
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("uv must be finite: " + v);
            }
        }
        for (int packed : light) {
            if ((packed & ~LIGHT_MASK) != 0) {
                throw new IllegalArgumentException(
                        "packed light must be block | (sky << 8) with levels 0..15: " + packed);
            }
        }
        if (faceDirection < FACE_NEG_X || faceDirection > FACE_POS_Z) {
            throw new IllegalArgumentException(
                    "faceDirection must be 0..5, got " + faceDirection);
        }
        positions = positions.clone();
        uvs = uvs.clone();
        argb = argb.clone();
        light = light.clone();
    }

    /** Copy of the 12 section-local position floats. Still origin-free. */
    @Override
    public float[] positions() {
        return positions.clone();
    }

    /** Copy of the 8 uv floats. */
    @Override
    public float[] uvs() {
        return uvs.clone();
    }

    /** Copy of the 4 packed ARGB corner colours. */
    @Override
    public int[] argb() {
        return argb.clone();
    }

    /** Copy of the 4 packed light values, {@code block | (sky << 8)}. */
    @Override
    public int[] light() {
        return light.clone();
    }

    /** Outward unit normal x component, derived from {@link #faceDirection}. */
    public float normalX() {
        return faceDirection == FACE_NEG_X ? -1.0f
                : faceDirection == FACE_POS_X ? 1.0f : 0.0f;
    }

    /** Outward unit normal y component, derived from {@link #faceDirection}. */
    public float normalY() {
        return faceDirection == FACE_NEG_Y ? -1.0f
                : faceDirection == FACE_POS_Y ? 1.0f : 0.0f;
    }

    /** Outward unit normal z component, derived from {@link #faceDirection}. */
    public float normalZ() {
        return faceDirection == FACE_NEG_Z ? -1.0f
                : faceDirection == FACE_POS_Z ? 1.0f : 0.0f;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof PaintedQuad that)) {
            return false;
        }
        return faceDirection == that.faceDirection
                && Arrays.equals(positions, that.positions)
                && Arrays.equals(uvs, that.uvs)
                && Arrays.equals(argb, that.argb)
                && Arrays.equals(light, that.light)
                && paint.equals(that.paint);
    }

    @Override
    public int hashCode() {
        int result = Arrays.hashCode(positions);
        result = 31 * result + Arrays.hashCode(uvs);
        result = 31 * result + Arrays.hashCode(argb);
        result = 31 * result + Arrays.hashCode(light);
        result = 31 * result + paint.hashCode();
        result = 31 * result + faceDirection;
        return result;
    }

    @Override
    public String toString() {
        return "PaintedQuad[face=" + faceDirection
                + ", paint=" + paint
                + ", positions=" + Arrays.toString(positions)
                + ", uvs=" + Arrays.toString(uvs)
                + ", argb=" + Arrays.toString(argb)
                + ", light=" + Arrays.toString(light) + "]";
    }
}
