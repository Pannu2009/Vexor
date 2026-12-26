package com.arzh.vexor.client.render.draw;

import java.util.Objects;

/**
 * Everything one terrain frame needs that is not per-section: camera
 * position (double, for exact origin subtraction), the view-projection
 * matrix, and the fragment-shader environment uniforms. The atlas texture
 * id is owned by the caller — the bridge binds it for the frame and never
 * creates or deletes it.
 *
 * <p>Arrays are defensively copied on construction and on access, so a
 * caller mutating its matrix mid-frame cannot tear a frame in half.
 */
public record FrameState(
        double cameraX,
        double cameraY,
        double cameraZ,
        float[] viewProjection,
        int atlasTexture,
        float alphaCutoff,
        float[] skyLightColour,
        float[] fogColour,
        float fogStart,
        float fogEnd) {

    public FrameState {
        Objects.requireNonNull(viewProjection, "viewProjection");
        Objects.requireNonNull(skyLightColour, "skyLightColour");
        Objects.requireNonNull(fogColour, "fogColour");
        if (viewProjection.length != 16) {
            throw new IllegalArgumentException(
                    "viewProjection must be a 4x4 matrix (16 floats), got " + viewProjection.length);
        }
        if (skyLightColour.length != 3 || fogColour.length != 3) {
            throw new IllegalArgumentException("colours must be RGB triples");
        }
        if (alphaCutoff < 0.0f || alphaCutoff > 1.0f) {
            throw new IllegalArgumentException("alphaCutoff outside 0..1: " + alphaCutoff);
        }
        viewProjection = viewProjection.clone();
        skyLightColour = skyLightColour.clone();
        fogColour = fogColour.clone();
    }

    @Override
    public float[] viewProjection() {
        return viewProjection.clone();
    }

    @Override
    public float[] skyLightColour() {
        return skyLightColour.clone();
    }

    @Override
    public float[] fogColour() {
        return fogColour.clone();
    }
}
