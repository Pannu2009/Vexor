package com.arzh.vexor.dynamicfix.common.mixin.perf.flat_climate_search;

import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.RequiresFeatureLevel;
import com.arzh.vexor.dynamicfix.duck.IFlatClimateTree;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Routes climate lookups through the flattened tree when one was built.
 * Subclasses keep the vanilla path, since they may override the search with
 * their own distance metric.
 */
@Mixin(Climate.ParameterList.class)
@RequiresFeatureLevel(FeatureLevel.BETA)
public class ClimateParameterListMixin<T> {
    @Shadow
    @Final
    private Climate.RTree<T> index;

    @SuppressWarnings("unchecked")
    @WrapMethod(method = "findValueIndex(Lnet/minecraft/world/level/biome/Climate$TargetPoint;)Ljava/lang/Object;")
    private T dynamicfix$searchFlattened(Climate.TargetPoint target, Operation<T> original) {
        IFlatClimateTree<T> tree = (IFlatClimateTree<T>) (Object) index;
        boolean plainParameterList = (Object) getClass() == Climate.ParameterList.class;
        if (!plainParameterList || !tree.dynamicfix$hasFlatTree()) {
            return original.call(target);
        }
        return tree.dynamicfix$findValueFlat(target);
    }
}
