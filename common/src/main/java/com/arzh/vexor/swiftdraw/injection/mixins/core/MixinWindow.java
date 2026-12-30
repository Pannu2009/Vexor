package com.arzh.vexor.swiftdraw.injection.mixins.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.core.BufferAllocatorPool;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public abstract class MixinWindow {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void swiftdraw$windowReady(CallbackInfo ci) {
        SwiftDraw.windowInit();
    }

    @Inject(method = "updateDisplay", at = @At("HEAD"))
    private void swiftdraw$frameEnded(CallbackInfo ci) {
        BufferAllocatorPool.onEndFrame();
    }
}
