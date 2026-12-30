package com.arzh.vexor.trimkit.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.debug.GameEventListenerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** With no tracked events or listeners, the game-event debug pass draws nothing. */
@Mixin(GameEventListenerRenderer.class)
public abstract class GameEventMarkerGateMixin {
    @Shadow
    private final List<?> trackedGameEvents = null;

    @Shadow
    private final List<?> trackedListeners = null;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void trimkit$skipWhenNothingTracked(PoseStack pose, MultiBufferSource buffers,
                                                double camX, double camY, double camZ, CallbackInfo ci) {
        boolean idle = this.trackedGameEvents.isEmpty() && this.trackedListeners.isEmpty();
        if (idle) {
            ci.cancel();
        }
    }
}
