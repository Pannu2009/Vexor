package com.arzh.vexor.dynamicfix.common.mixin.perf.flat_climate_search;

import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets the flat-tree builder walk a subtree's children. */
@Mixin(Climate.RTree.SubTree.class)
public interface ClimateRTreeSubTreeAccessor {
    @Accessor("children")
    Climate.RTree.Node<?>[] dynamicfix$getChildren();
}
