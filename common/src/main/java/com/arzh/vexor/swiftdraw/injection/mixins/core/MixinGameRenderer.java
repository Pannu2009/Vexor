package com.arzh.vexor.swiftdraw.injection.mixins.core;

import com.arzh.vexor.swiftdraw.feature.batching.BatchingBuffers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {

    // World rendering must not land in the HUD batch.
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private MultiBufferSource.BufferSource swiftdraw$worldBuffers(RenderBuffers buffers) {
        return BatchingBuffers.getNonBatchingEntityVertexConsumers();
    }

    // Anything other mods drew into the vanilla buffers gets flushed here,
    // right after the GUI flush, so it cannot leak into the next frame.
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;flush()V", shift = At.Shift.AFTER))
    private void swiftdraw$drainStrayBuffers(DeltaTracker tickCounter, boolean tick, CallbackInfo ci) {
        RenderBuffers buffers = Minecraft.getInstance().renderBuffers();
        buffers.bufferSource().endBatch();
        buffers.outlineBufferSource().endOutlineBatch();
    }
}
