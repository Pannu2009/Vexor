package com.arzh.vexor.swiftdraw.injection.mixins.core.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisplayRenderer.TextDisplayRenderer.class)
public abstract class MixinTextDisplayEntityRenderer {

    @Unique
    private static final int SEE_THROUGH_FLAG = 2;

    // See-through text needs its background on screen before the glyphs,
    // so flush the batch at the second lines() lookup.
    @Inject(method = "renderInner(Lnet/minecraft/world/entity/Display$TextDisplay;Lnet/minecraft/world/entity/Display$TextDisplay$TextRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Display$TextDisplay$CachedInfo;lines()Ljava/util/List;", ordinal = 1))
    private void swiftdraw$flushBackgroundFirst(Display.TextDisplay entity, Display.TextDisplay.TextRenderState data, PoseStack pose, MultiBufferSource buffers, int light, float partialTick, CallbackInfo ci) {
        if ((data.flags() & SEE_THROUGH_FLAG) != 0
                && buffers instanceof MultiBufferSource.BufferSource immediate) {
            immediate.endBatch();
        }
    }
}
