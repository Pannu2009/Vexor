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
    private static boolean vexor$observed;
    @Inject(method = "start()V", at = @At("HEAD"), cancellable = true)
    private void vexor$skipTutorial(CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("TutorialMixin");
        }
        if (VexorConfig.moduleAllowed("small-skips") && VexorConfig.skipTutorial) {
            ci.cancel();
        }
    }
}
