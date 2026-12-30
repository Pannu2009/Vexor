package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_dfu;

import com.arzh.vexor.dynamicfix.dfu.DFUBlaster;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.datafixers.DataFixerBuilder;
import net.minecraft.util.datafix.DataFixers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Once the fixer is built, arm the periodic clearing of its internal caches. */
@Mixin(DataFixers.class)
public class DataFixersMixin {
    @ModifyReturnValue(method = "createFixerUpper", at = @At("RETURN"))
    private static DataFixerBuilder.Result dynamicfix$armCacheClearing(DataFixerBuilder.Result built) {
        DFUBlaster.blastMaps();
        return built;
    }
}
