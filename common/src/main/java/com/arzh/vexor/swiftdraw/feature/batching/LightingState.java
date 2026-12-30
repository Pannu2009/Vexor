package com.arzh.vexor.swiftdraw.feature.batching;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Snapshot of the two shader light directions. Batched HUD items keep
 * the lighting they were submitted with by wrapping their layer with
 * one of these. Value equality makes it usable as a cache key.
 */
public record LightingState(Vector3f lightDirection0, Vector3f lightDirection1) {

    private static final Deque<LightingState> SAVED = new ArrayDeque<>();

    public static LightingState current() {
        Vector3f[] directions = RenderSystem.shaderLightDirections;
        return new LightingState(directions[0], directions[1]);
    }

    /** Pushes the live lighting, then applies this one. Pair with {@link #revert()}. */
    public void saveAndApply() {
        SAVED.push(current());
        apply();
    }

    /** Restores the lighting pushed by {@link #saveAndApply()}. */
    public void revert() {
        SAVED.pop().apply();
    }

    public void apply() {
        RenderSystem.setShaderLights(lightDirection0, lightDirection1);
    }
}
