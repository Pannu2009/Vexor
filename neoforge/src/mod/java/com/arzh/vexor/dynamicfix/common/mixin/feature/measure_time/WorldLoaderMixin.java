package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.google.common.base.Stopwatch;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.server.WorldLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** Times the initial datapack load and reports the elapsed duration. */
@Mixin(WorldLoader.class)
public class WorldLoaderMixin {
    @Inject(method = "load", at = @At("HEAD"))
    private static void dynamicfix$beginTiming(CallbackInfoReturnable<CompletableFuture<?>> cir,
                                                 @Share("stopwatch") LocalRef<Stopwatch> sharedTimer) {
        sharedTimer.set(Stopwatch.createStarted());
    }

    @ModifyReturnValue(method = "load", at = @At("RETURN"))
    private static CompletableFuture<?> dynamicfix$reportWhenDone(CompletableFuture<?> pending,
                                                                    @Share("stopwatch") LocalRef<Stopwatch> sharedTimer) {
        Stopwatch timer = sharedTimer.get();
        if (timer == null) {
            return pending;
        }
        return pending.whenComplete((result, failure) -> {
            timer.stop();
            DynamicFix.LOGGER.warn("Initial datapack load took {}", timer);
        });
    }
}
