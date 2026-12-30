package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.world.level.biome.Climate;

/** Flattened climate-tree lookup added to the climate parameter list. */
public interface IFlatClimateTree<T> {
    boolean dynamicfix$hasFlatTree();

    T dynamicfix$findValueFlat(Climate.TargetPoint target);
}
