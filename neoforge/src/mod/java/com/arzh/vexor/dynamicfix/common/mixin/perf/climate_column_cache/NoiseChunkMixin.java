package com.arzh.vexor.dynamicfix.common.mixin.perf.climate_column_cache;

import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.RequiresFeatureLevel;
import com.arzh.vexor.dynamicfix.world.gen.HeightInvariance;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Climate components that do not vary with height only need one cached value
 * per (x, z) column. Wrapping those in a flat cache avoids recomputing the
 * same column value for every y level sampled.
 */
@Mixin(NoiseChunk.class)
@RequiresFeatureLevel(FeatureLevel.BETA)
public abstract class NoiseChunkMixin {

    @Shadow
    protected abstract DensityFunction wrap(DensityFunction densityFunction);

    @ModifyReturnValue(method = "cachedClimateSampler", at = @At("RETURN"))
    private Climate.Sampler dynamicfix$cacheColumns(Climate.Sampler sampler) {
        return new Climate.Sampler(
                dynamicfix$maybeColumnCached(sampler.temperature()),
                dynamicfix$maybeColumnCached(sampler.humidity()),
                dynamicfix$maybeColumnCached(sampler.continentalness()),
                dynamicfix$maybeColumnCached(sampler.erosion()),
                dynamicfix$maybeColumnCached(sampler.depth()),
                dynamicfix$maybeColumnCached(sampler.weirdness()),
                sampler.spawnTarget());
    }

    @Unique
    private DensityFunction dynamicfix$maybeColumnCached(DensityFunction function) {
        return HeightInvariance.ignoresY(function)
                ? this.wrap(DensityFunctions.flatCache(function))
                : function;
    }
}
