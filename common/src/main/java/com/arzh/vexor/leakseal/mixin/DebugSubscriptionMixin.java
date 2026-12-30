package com.arzh.vexor.leakseal.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.debugchart.DebugSampleSubscriptionTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Iterator;

/**
 * Handled debug-sample subscriptions are removed from the tracker's iterator
 * as they are processed, so finished subscriptions do not accumulate.
 */
@Mixin(DebugSampleSubscriptionTracker.class)
public class DebugSubscriptionMixin {

    @Inject(method = "handleSubscriptions",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/Iterator;next()Ljava/lang/Object;",
                    shift = At.Shift.AFTER))
    private void dropHandledSubscription(long millis, int tick, CallbackInfo ci,
                                         @Local(index = 4) Iterator<?> iterator) {
        iterator.remove();
    }
}
