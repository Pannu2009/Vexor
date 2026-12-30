package com.arzh.vexor.dynamicfix.common.mixin.perf.remove_biome_temperature_cache;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * The per-biome temperature cache costs more than recomputing the height
 * adjustment, so temperature is derived directly every time.
 */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Shadow
    protected abstract float getHeightAdjustedTemperature(BlockPos pos);

    @Overwrite
    private float getTemperature(BlockPos pos) {
        return getHeightAdjustedTemperature(pos);
    }
}
