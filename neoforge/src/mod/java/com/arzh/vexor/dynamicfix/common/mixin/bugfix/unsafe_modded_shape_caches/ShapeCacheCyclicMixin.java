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

/** Swaps Cyclic's plain shape cache for a concurrent map at class-init time. */
@Pseudo
@Mixin(targets = {"com/lothrazar/cyclic/block/cable/ShapeCache"}, remap = false)
@RequiresMod("cyclic")
@SuppressWarnings("rawtypes")
public class ShapeCacheCyclicMixin {
    @Shadow
    @Final
    @Mutable
    private static final Map CACHE = new ConcurrentHashMap();

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void dynamicfix$announceThreadSafeCache(CallbackInfo callback) {
        DynamicFix.LOGGER.info("Made Cyclic shape cache map thread-safe");
    }
}
