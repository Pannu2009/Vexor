package com.arzh.vexor.swiftdraw.feature.batching;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.ArrayDeque;
import java.util.Deque;

/** Snapshot of blend + depth-test GL state, with a save/revert stack. */
public record BlendFuncDepthFuncState(boolean blendEnabled, boolean depthTestEnabled,
                                      int blendSrcRgb, int blendSrcAlpha,
                                      int blendDstRgb, int blendDstAlpha,
                                      int depthFunc) {

    private static final Deque<BlendFuncDepthFuncState> SAVED = new ArrayDeque<>();

    public static BlendFuncDepthFuncState current() {
        return new BlendFuncDepthFuncState(
            GlStateManager.BLEND.mode.enabled,
            GlStateManager.DEPTH.mode.enabled,
            GlStateManager.BLEND.srcRgb,
            GlStateManager.BLEND.srcAlpha,
            GlStateManager.BLEND.dstRgb,
            GlStateManager.BLEND.dstAlpha,
            GlStateManager.DEPTH.func);
    }

    /** Pushes the live state, then applies this one. Pair with {@link #revert()}. */
    public void saveAndApply() {
        SAVED.push(current());
        apply();
    }

    /** Restores the state pushed by {@link #saveAndApply()}. */
    public void revert() {
        SAVED.pop().apply();
    }

    public void apply() {
        if (blendEnabled) {
            RenderSystem.enableBlend();
        } else {
            RenderSystem.disableBlend();
        }
        RenderSystem.blendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
        if (depthTestEnabled) {
            RenderSystem.enableDepthTest();
        } else {
            RenderSystem.disableDepthTest();
        }
        RenderSystem.depthFunc(depthFunc);
    }
}
