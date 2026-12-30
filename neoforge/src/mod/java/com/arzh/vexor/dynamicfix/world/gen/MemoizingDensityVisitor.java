package com.arzh.vexor.dynamicfix.world.gen;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import java.util.Map;

/**
 * Density-function visitor that delegates the actual work while carrying
 * identity-keyed memo tables other passes populate and consult.
 */
public final class MemoizingDensityVisitor implements DensityFunction.Visitor {
    private final DensityFunction.Visitor delegate;
    public final Map<DensityFunction, DensityFunction> holders = new Reference2ObjectOpenHashMap<>();
    public final Map<DensityFunction, DensityFunctions.Spline.Coordinate> coordinates =
            new Reference2ObjectOpenHashMap<>();

    public MemoizingDensityVisitor(DensityFunction.Visitor delegate) {
        this.delegate = delegate;
    }

    @Override
    public DensityFunction apply(DensityFunction function) {
        return this.delegate.apply(function);
    }

    @Override
    public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise) {
        return this.delegate.visitNoise(noise);
    }
}
