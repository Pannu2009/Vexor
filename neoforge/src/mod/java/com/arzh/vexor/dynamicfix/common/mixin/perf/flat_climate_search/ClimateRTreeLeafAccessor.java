package com.arzh.vexor.dynamicfix.common.mixin.perf.flat_climate_search;

import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the payload stored in a climate R-tree leaf. */
@Mixin(Climate.RTree.Leaf.class)
public interface ClimateRTreeLeafAccessor {

    @Accessor("value")
    Object dynamicfix$getValue();
}
