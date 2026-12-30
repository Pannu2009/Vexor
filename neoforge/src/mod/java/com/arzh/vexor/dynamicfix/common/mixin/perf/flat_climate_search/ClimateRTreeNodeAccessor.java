package com.arzh.vexor.dynamicfix.common.mixin.perf.flat_climate_search;

import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Climate.RTree.Node.class)
public interface ClimateRTreeNodeAccessor {
    @Accessor("parameterSpace")
    Climate.Parameter[] dynamicfix$getParameterSpace();
}
