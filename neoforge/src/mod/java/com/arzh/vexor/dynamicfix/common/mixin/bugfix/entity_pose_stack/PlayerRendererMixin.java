package com.arzh.vexor.dynamicfix.common.mixin.bugfix.entity_pose_stack;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@ClientOnlyMixin
@Mixin(PlayerRenderer.class)
public class PlayerRendererMixin {
    @Redirect(
            method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;",
                    ordinal = 0))
    private Event dynamicfix$dispatchPreRender(IEventBus bus, Event event) {
        RenderPlayerEvent.Pre preEvent = (RenderPlayerEvent.Pre) event;
        PoseStack poses = preEvent.getPoseStack();
        int depthBeforeDispatch = ((PoseStackAccessor) poses).getPoseStack().size();

        bus.post(event);

        // Cancellation skips the renderer's own pop, so unwind listener pushes here.
        if (preEvent.isCanceled()) {
            int surplus = ((PoseStackAccessor) poses).getPoseStack().size() - depthBeforeDispatch;
            for (int i = 0; i < surplus; i++) {
                poses.popPose();
            }
        }
        return event;
    }
}
