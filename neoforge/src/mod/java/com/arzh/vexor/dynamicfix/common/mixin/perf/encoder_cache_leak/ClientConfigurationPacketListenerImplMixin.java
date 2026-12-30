package com.arzh.vexor.dynamicfix.common.mixin.perf.encoder_cache_leak;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops cached component encoders once configuration finishes. */
@Mixin(ClientConfigurationPacketListenerImpl.class)
@ClientOnlyMixin
public class ClientConfigurationPacketListenerImplMixin {
    @Inject(method = "handleConfigurationFinished", at = @At("RETURN"))
    private void dynamicfix$flushEncoderCache(CallbackInfo ci) {
        ((EncoderCacheAccessor) DataComponentsAccessor.dynamicfix$getCache())
                .dynamicfix$getCache().invalidateAll();
    }
}
