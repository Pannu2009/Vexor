package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import net.minecraft.client.tutorial.Tutorial;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional tutorial skip (default off; it changes new-player UX). */
@Mixin(Tutorial.class)
public abstract class TutorialMixin {
    @Inject(method = "start()V", at = @At("HEAD"), cancellable = true)
    private void vexor$skipTutorial(CallbackInfo ci) {
        MixinDiagnosticsLog.mark("TutorialMixin");
        if (VexorConfig.moduleAllowed("small-skips") && VexorConfig.skipTutorial) {
            ci.cancel();
        }
    }
}
