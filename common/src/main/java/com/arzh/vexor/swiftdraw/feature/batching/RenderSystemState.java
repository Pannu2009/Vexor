package com.arzh.vexor.swiftdraw.feature.batching;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;

/** Snapshot of the shader-related render state, for save/restore around a flush. */
public record RenderSystemState(int texture0, int texture1, int texture2,
                                ShaderInstance program, float[] color, float lineWidth,
                                BlendFuncDepthFuncState blendAndDepth) {

    public static RenderSystemState current() {
        return new RenderSystemState(
            RenderSystem.getShaderTexture(0),
            RenderSystem.getShaderTexture(1),
            RenderSystem.getShaderTexture(2),
            RenderSystem.getShader(),
            RenderSystem.getShaderColor().clone(),
            RenderSystem.getShaderLineWidth(),
            BlendFuncDepthFuncState.current());
    }

    public void apply() {
        RenderSystem.setShaderTexture(0, texture0);
        RenderSystem.setShaderTexture(1, texture1);
        RenderSystem.setShaderTexture(2, texture2);
        RenderSystem.setShader(() -> program);
        RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        RenderSystem.lineWidth(lineWidth);
        blendAndDepth.apply();
    }
}
