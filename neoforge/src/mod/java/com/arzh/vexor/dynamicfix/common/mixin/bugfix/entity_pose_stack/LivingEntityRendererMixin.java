package com.arzh.vexor.dynamicfix.common.mixin.bugfix.entity_pose_stack;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@ClientOnlyMixin
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererMixin {
    @Redirect(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;",
                    ordinal = 0))
    private Event dynamicfix$dispatchPreRender(IEventBus bus, Event event) {
        RenderLivingEvent.Pre preEvent = (RenderLivingEvent.Pre) event;
        PoseStack poses = preEvent.getPoseStack();
        int depthBeforeDispatch = ((PoseStackAccessor) poses).getPoseStack().size();

        bus.post(event);

        // A cancelled render never reaches the matching pop in the renderer,
        // so discard only the entries listeners added during dispatch.
        if (preEvent.isCanceled()) {
            int surplus = ((PoseStackAccessor) poses).getPoseStack().size() - depthBeforeDispatch;
            for (int i = 0; i < surplus; i++) {
                poses.popPose();
            }
        }
        return event;
    }
}
