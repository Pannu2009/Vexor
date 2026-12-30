package com.arzh.vexor.dynamicfix.common.mixin.perf.model_optimizations;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.client.renderer.block.model.MultiVariant;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;
import java.util.function.Function;

/** Resolves each distinct variant model once, however often it is listed. */
@Mixin(value = MultiVariant.class, priority = 700)
@ClientOnlyMixin
public abstract class MultiVariantMixin {
    @Shadow
    public abstract List<Variant> getVariants();

    /**
     * @author Vexor DynamicFix
     * @reason Skip duplicate variant locations instead of resolving them repeatedly.
     */
    @Overwrite
    public void resolveParents(Function<ResourceLocation, UnbakedModel> modelGetter) {
        List<Variant> variants = this.getVariants();
        switch (variants.size()) {
            case 0 -> {
            }
            case 1 -> modelGetter.apply(variants.get(0).getModelLocation()).resolveParents(modelGetter);
            default -> {
                ObjectOpenHashSet<ResourceLocation> resolved = new ObjectOpenHashSet<>(variants.size());
                for (Variant variant : variants) {
                    ResourceLocation location = variant.getModelLocation();
                    if (resolved.add(location)) {
                        modelGetter.apply(location).resolveParents(modelGetter);
                    }
                }
            }
        }
    }
}
