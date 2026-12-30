package com.arzh.vexor.dynamicfix.common.mixin.perf.capability_list_compaction;

import com.arzh.vexor.dynamicfix.neoforge.caps.CapProviderGetter;
import com.arzh.vexor.dynamicfix.neoforge.caps.ITrackingCapEvent;
import com.llamalad7.mixinextras.sugar.Local;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Once capability registration finishes, collapses duplicate provider lists
 * for every capability that gained providers during the event. Running at
 * RETURN means providers added by other mixins are already in place.
 */
@Mixin(value = net.neoforged.neoforge.capabilities.CapabilityHooks.class, remap = false)
public class CapabilityHooksMixin {

    @Inject(method = "init", at = @At("RETURN"))
    private static void dynamicfix$compactProviderLists(CallbackInfo ci,
                                                        @Local(ordinal = 0) RegisterCapabilitiesEvent event) {
        if (event instanceof ITrackingCapEvent tracked) {
            tracked.dynamicfix$getTrackedCaps().forEach(CapProviderGetter::deduplicateCap);
        }
    }
}
