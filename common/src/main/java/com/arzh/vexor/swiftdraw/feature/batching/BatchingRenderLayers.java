package com.arzh.vexor.swiftdraw.feature.batching;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;

import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * Memoized plain-texture render types used to batch raw texture quads.
 * Keyed by texture id + the blend/depth state to draw with, so equal
 * submissions share one layer and merge.
 */
public final class BatchingRenderLayers {

    public static final BiFunction<Integer, BlendFuncDepthFuncState, RenderType> TEXTURE =
        Util.memoize((textureId, state) -> new SwiftDrawRenderType(
            "texture", DefaultVertexFormat.POSITION_TEX, state, textureId,
            GameRenderer::getPositionTexShader));

    public static final BiFunction<Integer, BlendFuncDepthFuncState, RenderType> COLORED_TEXTURE =
        Util.memoize((textureId, state) -> new SwiftDrawRenderType(
            "colored_texture", DefaultVertexFormat.POSITION_TEX_COLOR, state, textureId,
            GameRenderer::getPositionTexColorShader));

    private BatchingRenderLayers() {
    }

    private static final class SwiftDrawRenderType extends RenderType {

        SwiftDrawRenderType(String name, VertexFormat format, BlendFuncDepthFuncState state,
                            int textureId, Supplier<ShaderInstance> shader) {
            super("swiftdraw_" + name, format, VertexFormat.Mode.QUADS, 2048, false, false,
                () -> {
                    state.saveAndApply();
                    RenderSystem.setShaderTexture(0, textureId);
                    RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
                    RenderSystem.setShader(shader);
                },
                state::revert);
        }
    }
}
