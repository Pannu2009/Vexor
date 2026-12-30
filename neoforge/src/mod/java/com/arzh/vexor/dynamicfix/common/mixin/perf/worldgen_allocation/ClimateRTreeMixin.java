package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import com.arzh.vexor.dynamicfix.world.gen.ClimateRTreeBuilder;
import com.mojang.datafixers.util.Pair;
import java.util.List;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/** Tree construction goes through a lower-allocation builder. */
@Mixin(Climate.RTree.class)
public class ClimateRTreeMixin {
    /**
     * @author Vexor DynamicFix
     * @reason Build via ClimateRTreeBuilder instead of the vanilla allocation-heavy path.
     */
    @Overwrite
    public static <T> Climate.RTree<T> create(List<Pair<Climate.ParameterPoint, T>> points) {
        if (points.isEmpty()) {
            throw new IllegalArgumentException("Need at least one value to build the search tree.");
        }
        return new Climate.RTree<>(ClimateRTreeBuilder.build(points));
    }
}
