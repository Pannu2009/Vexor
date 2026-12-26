package com.arzh.vexor.mixin;

import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.arzh.vexor.feature.culling.ClientCulling;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Render-only entity culling hook. Decision logic lives in ClientCulling. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    private static boolean vexor$observed;
    @Inject(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$cullEntity(Entity entity, double x, double y, double z,
                                  float yaw, float partialTick, PoseStack poseStack,
                                  MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("EntityRenderDispatcherMixin");
        }
        if (ClientCulling.shouldHideEntity(entity)) ci.cancel();
    }
}
