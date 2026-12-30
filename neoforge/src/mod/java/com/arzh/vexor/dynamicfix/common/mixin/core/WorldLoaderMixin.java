package com.arzh.vexor.dynamicfix.common.mixin.core;

import com.arzh.vexor.dynamicfix.neoforge.load.MinecraftServerReloadTracker;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.server.WorldLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldLoader.class)
public class WorldLoaderMixin {
    @Inject(method = "load", at = @At("HEAD"))
    private static void dynamicfix$loadBegan(CallbackInfoReturnable<CompletableFuture<?>> callback) {
        MinecraftServerReloadTracker.ACTIVE_RELOADS += 1;
    }

    // Decrement on the loader's sync executor so the counter only drops
    // once the loaded value has been handed back on that thread.
    @ModifyReturnValue(method = "load", at = @At("RETURN"))
    private static <V> CompletableFuture<V> dynamicfix$loadFinished(
            CompletableFuture<V> loadFuture,
            @Local(ordinal = 1, argsOnly = true) Executor syncExecutor) {
        return loadFuture.thenApplyAsync(
                loadedValue -> {
                    MinecraftServerReloadTracker.ACTIVE_RELOADS -= 1;
                    return loadedValue;
                },
                syncExecutor);
    }
}
