package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import com.arzh.vexor.dynamicfix.world.gen.MemoizingDensityVisitor;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.spongepowered.asm.mixin.Mixin;

/**
 * When the visitor memoizes, a holder wrapping an already-mapped function
 * reuses that result instead of mapping the same function again.
 */
@Mixin(DensityFunctions.HolderHolder.class)
public class DensityFunctionsHolderHolderMixin {

    @WrapMethod(method = "mapAll")
    private DensityFunction dynamicfix$reuseMappedHolder(DensityFunction.Visitor visitor,
                                                         Operation<DensityFunction> original) {
        if (!(visitor instanceof MemoizingDensityVisitor memoizing)) {
            return original.call(visitor);
        }
        DensityFunction wrapped = ((DensityFunctions.HolderHolder) (Object) this).function().value();
        DensityFunction mapped = memoizing.holders.get(wrapped);
        if (mapped == null) {
            mapped = original.call(visitor);
            memoizing.holders.put(wrapped, mapped);
        }
        return mapped;
    }
}
