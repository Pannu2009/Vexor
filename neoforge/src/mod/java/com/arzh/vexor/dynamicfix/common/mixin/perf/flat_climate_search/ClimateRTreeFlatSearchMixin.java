package com.arzh.vexor.dynamicfix.common.mixin.perf.flat_climate_search;

import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.RequiresFeatureLevel;
import com.arzh.vexor.dynamicfix.duck.IFlatClimateLeaf;
import com.arzh.vexor.dynamicfix.duck.IFlatClimateTree;
import com.arzh.vexor.dynamicfix.world.gen.FlatClimateTree;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Builds a flattened copy of the climate tree at construction so biome
 * lookups can scan plain arrays instead of walking node objects.
 */
@Mixin(Climate.RTree.class)
@RequiresFeatureLevel(FeatureLevel.BETA)
public class ClimateRTreeFlatSearchMixin<T> implements IFlatClimateTree<T> {
    @Shadow
    @Final
    private Climate.RTree.Node<T> root;

    @Shadow
    @Final
    private ThreadLocal<Climate.RTree.Leaf<T>> lastResult;

    @Unique
    private FlatClimateTree<T> dynamicfix$flattened;

    @SuppressWarnings("unchecked")
    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$flattenTree(CallbackInfo ci) {
        this.dynamicfix$flattened = FlatClimateTree.build(this.root,
                node -> ((ClimateRTreeNodeAccessor) node).dynamicfix$getParameterSpace(),
                subTree -> (Climate.RTree.Node<T>[])
                        ((ClimateRTreeSubTreeAccessor) (Object) subTree).dynamicfix$getChildren(),
                (leaf, index) -> ((IFlatClimateLeaf) (Object) leaf).dynamicfix$setFlatIndex(index));
    }

    @Override
    public boolean dynamicfix$hasFlatTree() {
        return this.dynamicfix$flattened != null;
    }

    @SuppressWarnings("unchecked")
    @Override
    public T dynamicfix$findValueFlat(Climate.TargetPoint target) {
        Climate.RTree.Leaf<T> previous = this.lastResult.get();
        int previousIndex = previous == null
                ? -1
                : ((IFlatClimateLeaf) (Object) previous).dynamicfix$getFlatIndex();
        Climate.RTree.Leaf<T> winner =
                this.dynamicfix$flattened.search(target, previous, previousIndex);
        if (winner != previous) {
            this.lastResult.set(winner);
        }
        return (T) ((ClimateRTreeLeafAccessor) (Object) winner).dynamicfix$getValue();
    }
}
