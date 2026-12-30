package com.arzh.vexor.dynamicfix.common.mixin.perf.flat_climate_search;

import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.RequiresFeatureLevel;
import com.arzh.vexor.dynamicfix.duck.IFlatClimateLeaf;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Carries a leaf's position inside the flattened climate tree. */
@Mixin(Climate.RTree.Leaf.class)
@RequiresFeatureLevel(FeatureLevel.BETA)
public class ClimateRTreeLeafMixin implements IFlatClimateLeaf {
    @Unique
    private int dynamicfix$flatIndex = -1;

    @Override
    public int dynamicfix$getFlatIndex() {
        return this.dynamicfix$flatIndex;
    }

    @Override
    public void dynamicfix$setFlatIndex(int index) {
        this.dynamicfix$flatIndex = index;
    }
}
