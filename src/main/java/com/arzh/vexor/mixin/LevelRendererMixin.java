package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rain/snow visual toggle. Weather, sounds and gameplay are untouched. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    private static boolean vexor$observed;
    @Inject(method = "renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$hideRainAndSnow(LightTexture lightTexture, float partialTick,
                                       double camX, double camY, double camZ, CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("LevelRendererMixin");
        }
        if (VexorConfig.moduleAllowed("popups-weather") && !VexorConfig.showRainAndSnow) {
            ci.cancel();
        }
    }
}
