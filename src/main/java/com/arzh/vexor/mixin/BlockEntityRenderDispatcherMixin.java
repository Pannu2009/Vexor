package com.arzh.vexor.mixin;

import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.arzh.vexor.feature.culling.ClientCulling;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Render-only block-entity distance culling hook. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    private static boolean vexor$observed;
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$cullBlockEntity(BlockEntity blockEntity, float partialTick,
                                       PoseStack poseStack, MultiBufferSource bufferSource,
                                       CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("BlockEntityRenderDispatcherMixin");
        }
        if (ClientCulling.shouldHideBlockEntity(blockEntity)) ci.cancel();
    }
}
