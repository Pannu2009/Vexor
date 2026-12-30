package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import com.arzh.vexor.dynamicfix.world.gen.MemoizingDensityVisitor;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.spongepowered.asm.mixin.Mixin;

/**
 * When the visiting pass memoises, spline coordinates wrapping the same
 * density function are mapped once and shared.
 */
@Mixin(DensityFunctions.Spline.Coordinate.class)
public class SplineCoordinateMixin {
    @WrapMethod(method = "mapAll")
    private DensityFunctions.Spline.Coordinate dynamicfix$shareMappedCoordinate(
            DensityFunction.Visitor visitor,
            Operation<DensityFunctions.Spline.Coordinate> original) {
        if (!(visitor instanceof MemoizingDensityVisitor memoising)) {
            return original.call(visitor);
        }
        DensityFunction wrapped =
                ((DensityFunctions.Spline.Coordinate) (Object) this).function().value();
        DensityFunctions.Spline.Coordinate mapped = memoising.coordinates.get(wrapped);
        if (mapped == null) {
            mapped = original.call(visitor);
            memoising.coordinates.put(wrapped, mapped);
        }
        return mapped;
    }
}
