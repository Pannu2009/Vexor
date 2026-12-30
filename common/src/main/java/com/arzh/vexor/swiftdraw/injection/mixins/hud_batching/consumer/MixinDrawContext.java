package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching.consumer;

import com.arzh.vexor.swiftdraw.feature.batching.BatchingRenderLayers;
import com.arzh.vexor.swiftdraw.feature.batching.BlendFuncDepthFuncState;
import com.arzh.vexor.swiftdraw.feature.batching.HudBatchingBufferSource;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiFunction;

/**
 * While the HUD is batching, GuiGraphics operations that would normally
 * draw immediately (fills, textured quads, flushes) are folded into the
 * batch instead, with the shader colour baked into vertex colours.
 */
@Mixin(value = GuiGraphics.class, priority = 1500)
public abstract class MixinDrawContext {

    @Shadow
    @Final
    private PoseStack pose;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Mutable
    public MultiBufferSource.BufferSource bufferSource;

    @Unique
    private boolean swiftdraw$batchingHud() {
        return this.bufferSource instanceof HudBatchingBufferSource;
    }

    @ModifyVariable(method = "fill(Lnet/minecraft/client/renderer/RenderType;IIIIII)V", at = @At("HEAD"), index = 7, argsOnly = true)
    private int swiftdraw$fillColour(int color) {
        return this.swiftdraw$batchingHud() ? this.swiftdraw$applyShaderColour(color) : color;
    }

    @ModifyVariable(method = "fillGradient(Lnet/minecraft/client/renderer/RenderType;IIIIIII)V", at = @At("HEAD"), index = 6, argsOnly = true)
    private int swiftdraw$gradientStartColour(int color) {
        return this.swiftdraw$batchingHud() ? this.swiftdraw$applyShaderColour(color) : color;
    }

    @ModifyVariable(method = "fillGradient(Lnet/minecraft/client/renderer/RenderType;IIIIIII)V", at = @At("HEAD"), index = 7, argsOnly = true)
    private int swiftdraw$gradientEndColour(int color) {
        return this.swiftdraw$batchingHud() ? this.swiftdraw$applyShaderColour(color) : color;
    }

    @Inject(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V", at = @At("HEAD"), cancellable = true)
    private void swiftdraw$batchBlit(ResourceLocation texture, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2, CallbackInfo ci) {
        if (!this.swiftdraw$batchingHud()) {
            return;
        }
        ci.cancel();
        float[] shader = RenderSystem.getShaderColor();
        int r = swiftdraw$channel(shader[0]);
        int g = swiftdraw$channel(shader[1]);
        int b = swiftdraw$channel(shader[2]);
        int a = swiftdraw$channel(shader[3]);
        boolean untinted = r == 255 && g == 255 && b == 255 && a == 255;
        VertexConsumer consumer = this.swiftdraw$layerConsumer(texture,
            untinted ? BatchingRenderLayers.TEXTURE : BatchingRenderLayers.COLORED_TEXTURE);
        Matrix4f matrix = this.pose.last().pose();
        int[][] corners = {{x1, y2}, {x2, y2}, {x2, y1}, {x1, y1}};
        float[][] uvs = {{u1, v2}, {u2, v2}, {u2, v1}, {u1, v1}};
        for (int i = 0; i < corners.length; i++) {
            VertexConsumer vertex = consumer.addVertex(matrix, corners[i][0], corners[i][1], z)
                .setUv(uvs[i][0], uvs[i][1]);
            if (!untinted) {
                vertex.setColor(r, g, b, a);
            }
        }
    }

    @Inject(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void swiftdraw$batchTintedBlit(ResourceLocation texture, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2, float red, float green, float blue, float alpha, CallbackInfo ci) {
        if (!this.swiftdraw$batchingHud()) {
            return;
        }
        ci.cancel();
        int packed = (int) (alpha * 255) << 24 | (int) (red * 255) << 16
            | (int) (green * 255) << 8 | (int) (blue * 255);
        int color = this.swiftdraw$applyShaderColour(packed);
        RenderSystem.enableBlend();
        VertexConsumer consumer = this.swiftdraw$layerConsumer(texture, BatchingRenderLayers.COLORED_TEXTURE);
        Matrix4f matrix = this.pose.last().pose();
        int[][] corners = {{x1, y2}, {x2, y2}, {x2, y1}, {x1, y1}};
        float[][] uvs = {{u1, v2}, {u2, v2}, {u2, v1}, {u1, v1}};
        for (int i = 0; i < corners.length; i++) {
            consumer.addVertex(matrix, corners[i][0], corners[i][1], z)
                .setUv(uvs[i][0], uvs[i][1]).setColor(color);
        }
        RenderSystem.disableBlend();
    }

    @Inject(method = "flushIfUnmanaged", at = @At("HEAD"), cancellable = true)
    private void swiftdraw$noUnmanagedFlush(CallbackInfo ci) {
        if (this.swiftdraw$batchingHud()) {
            ci.cancel();
        }
    }

    @WrapWithCondition(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;flush()V"))
    private boolean swiftdraw$keepItemInBatch(GuiGraphics graphics) {
        return !(graphics.bufferSource instanceof HudBatchingBufferSource);
    }

    @Unique
    private VertexConsumer swiftdraw$layerConsumer(ResourceLocation texture,
            BiFunction<Integer, BlendFuncDepthFuncState, RenderType> layerFactory) {
        int textureId = this.minecraft.getTextureManager().getTexture(texture).getId();
        return this.bufferSource.getBuffer(layerFactory.apply(textureId, BlendFuncDepthFuncState.current()));
    }

    @Unique
    private static int swiftdraw$channel(float value) {
        return Mth.clamp((int) (value * 255), 0, 255);
    }

    @Unique
    private int swiftdraw$applyShaderColour(int color) {
        float[] shader = RenderSystem.getShaderColor();
        int tint = swiftdraw$channel(shader[3]) << 24
            | swiftdraw$channel(shader[0]) << 16
            | swiftdraw$channel(shader[1]) << 8
            | swiftdraw$channel(shader[2]);
        return FastColor.ARGB32.multiply(color, tint);
    }
}
