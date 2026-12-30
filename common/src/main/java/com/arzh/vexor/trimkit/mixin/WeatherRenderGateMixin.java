package com.arzh.vexor.trimkit.mixin;

import com.arzh.vexor.trimkit.TrimSettings;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hard switch for precipitation rendering. */
@Mixin(LevelRenderer.class)
public abstract class WeatherRenderGateMixin {
    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void trimkit$weatherGate(LightTexture light, float partialTick,
                                     double camX, double camY, double camZ, CallbackInfo ci) {
        if (!TrimSettings.look().weatherRender) {
            ci.cancel();
        }
    }
}
