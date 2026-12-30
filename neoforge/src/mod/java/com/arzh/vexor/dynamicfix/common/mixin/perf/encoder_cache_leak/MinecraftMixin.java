package com.arzh.vexor.dynamicfix.common.mixin.perf.encoder_cache_leak;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The data-component encoder cache pins world data after leaving a world;
 * empty it whenever the client level goes away.
 */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public class MinecraftMixin {
    @Inject(method = {
            "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
            "clearClientLevel(Lnet/minecraft/client/gui/screens/Screen;)V"
    }, at = @At("RETURN"))
    private void dynamicfix$emptyEncoderCache(CallbackInfo ci) {
        EncoderCacheAccessor encoderCache =
                (EncoderCacheAccessor) DataComponentsAccessor.dynamicfix$getCache();
        encoderCache.dynamicfix$getCache().invalidateAll();
    }
}
