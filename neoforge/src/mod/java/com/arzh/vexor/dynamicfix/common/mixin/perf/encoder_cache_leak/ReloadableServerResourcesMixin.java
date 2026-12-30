package com.arzh.vexor.dynamicfix.common.mixin.perf.encoder_cache_leak;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.ReloadableServerResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;

/**
 * Clears the data-component encoder cache once a server resource reload
 * settles, whichever way it ends, so stale encoders are not retained.
 */
@Mixin(ReloadableServerResources.class)
public class ReloadableServerResourcesMixin {

    @ModifyReturnValue(method = "loadResources", at = @At("RETURN"))
    private static CompletableFuture<ReloadableServerResources> dynamicfix$clearEncoderCacheOnSettle(
            CompletableFuture<ReloadableServerResources> pending) {
        return pending.whenComplete((loaded, failure) ->
                ((EncoderCacheAccessor) DataComponentsAccessor.dynamicfix$getCache())
                        .dynamicfix$getCache().invalidateAll());
    }
}
