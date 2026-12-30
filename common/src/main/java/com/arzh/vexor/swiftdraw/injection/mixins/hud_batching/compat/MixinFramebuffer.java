package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching.compat;

import com.arzh.vexor.swiftdraw.feature.batching.BatchingBuffers;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderTarget.class)
public abstract class MixinFramebuffer {

    // Blitting a framebuffer mid-batch would break draw order; flush first.
    @Inject(method = "_blitToScreen", at = @At("HEAD"))
    private void swiftdraw$flushBeforeInterference(CallbackInfo ci) {
        if (BatchingBuffers.isHudBatching()) {
            BatchingBuffers.tryForceDrawHudBuffers();
        }
    }
}
