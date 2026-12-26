package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.LocalQuad;
import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.Objects;

/**
 * The ONE place a section origin is applied to geometry.
 *
 * <p>Everywhere else — bake, vault, blend, the vertex encoder — coordinates
 * are model-local. At draw time this transform turns a section address plus
 * a camera position into the {@code uSectionOriginMinusCamera} uniform the
 * terrain shader adds to decoded local positions. Camera-relative output
 * keeps float precision intact at world-border coordinates: the subtraction
 * happens in double precision here, once, instead of in f32 per vertex.
 */
public record SectionTransform(SectionAddress section) {

    public SectionTransform {
        Objects.requireNonNull(section, "section");
    }

    /**
     * Origin-minus-camera vector for the shader uniform, in blocks.
     * Computed in double, narrowed to float only at the end, when the
     * magnitude is bounded by render distance rather than world size.
     */
    public float[] originMinusCamera(double cameraX, double cameraY, double cameraZ) {
        return new float[]{
                (float) (section.originBlockX() - cameraX),
                (float) (section.originBlockY() - cameraY),
                (float) (section.originBlockZ() - cameraZ)};
    }

    /**
     * Places a local quad in camera-relative world space: returns 12 floats
     * (xyz per vertex) with the section origin added exactly once and the
     * camera subtracted. The input quad is not modified and its local
     * coordinates are read verbatim.
     */
    public float[] place(LocalQuad quad, double cameraX, double cameraY, double cameraZ) {
        Objects.requireNonNull(quad, "quad");
        float[] placed = new float[LocalQuad.VERTICES * 3];
        double ox = section.originBlockX() - cameraX;
        double oy = section.originBlockY() - cameraY;
        double oz = section.originBlockZ() - cameraZ;
        for (int i = 0; i < LocalQuad.VERTICES; i++) {
            placed[i * 3] = (float) (quad.x(i) + ox);
            placed[i * 3 + 1] = (float) (quad.y(i) + oy);
            placed[i * 3 + 2] = (float) (quad.z(i) + oz);
        }
        return placed;
    }
}
