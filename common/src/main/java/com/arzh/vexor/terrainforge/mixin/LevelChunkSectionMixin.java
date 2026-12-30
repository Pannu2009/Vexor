package com.arzh.vexor.terrainforge.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionMixin {
	@Unique
	private static final int QUARTS_PER_AXIS = 4;
	@Unique
	private static final int QUART_CELLS = QUARTS_PER_AXIS * QUARTS_PER_AXIS * QUARTS_PER_AXIS;

	@Shadow
	private PalettedContainerRO<Holder<Biome>> biomes;

	/**
	 * @author Arzh
	 * @reason Fill the recreated biome container with unchecked writes over
	 * the 4x4x4 quart cells instead of the checked setter.
	 */
	@Overwrite
	public void fillBiomesFromNoise(BiomeResolver biomeSupplier, Climate.Sampler sampler, int x, int y, int z) {
		PalettedContainer<Holder<Biome>> filled = this.biomes.recreate();
		for (int cell = 0; cell < QUART_CELLS; cell++) {
			int dx = cell & 3;
			int dz = (cell >> 2) & 3;
			int dy = cell >> 4;
			filled.getAndSetUnchecked(dx, dy, dz,
					biomeSupplier.getNoiseBiome(x + dx, y + dy, z + dz, sampler));
		}
		this.biomes = filled;
	}
}
