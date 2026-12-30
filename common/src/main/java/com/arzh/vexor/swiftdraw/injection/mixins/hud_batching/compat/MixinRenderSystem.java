package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching.compat;

import com.arzh.vexor.swiftdraw.feature.batching.BatchingBuffers;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderSystem.class, remap = false)
public abstract class MixinRenderSystem {

    // Matrix changes mid-batch would move already-queued vertices; flush first.
    @Inject(method = {"applyModelViewMatrix", "backupProjectionMatrix", "restoreProjectionMatrix"}, at = @At("HEAD"))
    private static void swiftdraw$flushBeforeInterference(CallbackInfo ci) {
        if (BatchingBuffers.isHudBatching()) {
            BatchingBuffers.tryForceDrawHudBuffers();
        }
    }
}
