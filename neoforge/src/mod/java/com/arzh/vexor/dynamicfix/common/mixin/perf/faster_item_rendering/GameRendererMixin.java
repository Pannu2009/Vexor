package com.arzh.vexor.dynamicfix.common.mixin.perf.faster_item_rendering;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.render.RenderState;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Publishes whether level rendering is in progress for the fast item path. */
@Mixin(GameRenderer.class)
@ClientOnlyMixin
public class GameRendererMixin {
    @Inject(method = "render",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V",
                    shift = At.Shift.BEFORE))
    private void dynamicfix$enterLevelRender(CallbackInfo ci) {
        RenderState.IS_RENDERING_LEVEL = true;
    }

    @Inject(method = "render",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V",
                    shift = At.Shift.AFTER))
    private void dynamicfix$leaveLevelRender(CallbackInfo ci) {
        RenderState.IS_RENDERING_LEVEL = false;
    }
}
