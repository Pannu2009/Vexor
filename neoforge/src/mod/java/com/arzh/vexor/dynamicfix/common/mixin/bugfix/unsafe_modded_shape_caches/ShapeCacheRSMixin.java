package com.arzh.vexor.dynamicfix.common.mixin.bugfix.unsafe_modded_shape_caches;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Refined Storage keeps its shape cache in a plain map that other threads
 * also touch. Replacing the initialiser with a concurrent map (the shadow
 * field below carries the new value into the target class) removes the race.
 */
@Pseudo
@Mixin(targets = {"com/refinedmods/refinedstorage/block/shape/ShapeCache"}, remap = false)
@RequiresMod("refinedstorage")
@SuppressWarnings("rawtypes")
public class ShapeCacheRSMixin {
    @Shadow
    @Final
    @Mutable
    private static final Map CACHE = new ConcurrentHashMap();

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void dynamicfix$announceThreadSafeCache(CallbackInfo ci) {
        DynamicFix.LOGGER.info("Made Refined Storage shape cache map thread-safe");
    }
}
