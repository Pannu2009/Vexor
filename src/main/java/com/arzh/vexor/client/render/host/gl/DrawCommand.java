package com.arzh.vexor.client.render.host.gl;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.SectionTransform;

import java.util.Objects;

/**
 * One ready-to-issue, per-section draw: a contiguous run of quads in the
 * arena that all belong to ONE section and ONE surface kind, plus the
 * transform that places that section.
 *
 * <p>The section (via {@link SectionTransform}) is part of the command, not
 * an afterthought, because vertices in the arena are model-local: the
 * section origin reaches the shader as a per-draw uniform
 * ({@code uSectionOriginMinusCamera}). A draw range without a section
 * therefore cannot be issued correctly — it has no origin to upload. That
 * is exactly the defect in {@code DrawBatch.mergedRanges()}: its
 * {@code DrawRange} carries only kind/firstVertex/quadCount and its merge
 * test is kind+contiguity only, so two neighbouring sections whose arena
 * ranges touch collapse into one range and the second section's quads
 * would be drawn at the first section's origin (or whichever origin the
 * caller happened to upload). {@link SectionDrawPlanner} is the fix; it
 * never merges across a section boundary.
 *
 * <p>Origin is carried as the {@link SectionTransform} rather than as
 * loose float fields so there is a single source of truth for the
 * origin-minus-camera arithmetic (double precision, narrowed once) and the
 * floats cannot drift out of sync with the section address.
 */
public record DrawCommand(
        SectionAddress section,
        SurfaceKind kind,
        int firstVertex,
        int quadCount,
        SectionTransform transform) {

    public DrawCommand {
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(transform, "transform");
        if (!transform.section().equals(section)) {
            throw new IllegalArgumentException(
                    "transform section " + transform.section() + " != command section " + section);
        }
        if (firstVertex < 0 || firstVertex % 4 != 0) {
            throw new IllegalArgumentException(
                    "firstVertex must be a non-negative quad boundary, got " + firstVertex);
        }
        if (quadCount <= 0) {
            throw new IllegalArgumentException("quadCount must be positive, got " + quadCount);
        }
    }

    /** Convenience constructor deriving the transform from the section. */
    public DrawCommand(SectionAddress section, SurfaceKind kind, int firstVertex, int quadCount) {
        this(section, kind, firstVertex, quadCount, new SectionTransform(section));
    }

    /** First vertex past this command's range. */
    public int endVertexExclusive() {
        return firstVertex + quadCount * 4;
    }

    /** Section origin in blocks (minimum corner), x. */
    public int originBlockX() {
        return section.originBlockX();
    }

    /** Section origin in blocks (minimum corner), y. */
    public int originBlockY() {
        return section.originBlockY();
    }

    /** Section origin in blocks (minimum corner), z. */
    public int originBlockZ() {
        return section.originBlockZ();
    }

    /**
     * The {@code uSectionOriginMinusCamera} uniform value for this command:
     * section origin minus camera, computed in double, narrowed to float.
     */
    public float[] originMinusCamera(double cameraX, double cameraY, double cameraZ) {
        return transform.originMinusCamera(cameraX, cameraY, cameraZ);
    }
}
