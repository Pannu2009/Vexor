package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.arzh.vexor.feature.skips.SkipLogic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * When the FOV-effect setting is off (scale 0), vanilla already returns
 * exactly 1.0; return it early and skip the effect math.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    private static boolean vexor$observed;
    @Inject(method = "getFieldOfViewModifier()F", at = @At("HEAD"), cancellable = true)
    private void vexor$skipFovEffectWhenOff(CallbackInfoReturnable<Float> cir) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("AbstractClientPlayerMixin");
        }
        try {
        if (VexorConfig.moduleAllowed("small-skips") && VexorConfig.skipFovEffectWhenOff
                && SkipLogic.fovEffectIsOff(Minecraft.getInstance().options.fovEffectScale().get())) {
            cir.setReturnValue(1.0F);
        }
        } catch (RuntimeException | LinkageError ignored) { /* fail open */ }
    }
}
