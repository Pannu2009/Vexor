package com.arzh.vexor.terrainforge.mixin;

import com.arzh.vexor.terrainforge.util.SectionWriter;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseFillMixin extends ChunkGenerator {
	@Shadow
	protected abstract ChunkAccess doFill(Blender blender, StructureManager structureManager,
			RandomState randomState, ChunkAccess chunk, int minimumCellY, int cellCountY);

	protected NoiseFillMixin(BiomeSource biomeSource) {
		super(biomeSource);
	}

	@Redirect(
			method = "doFill(Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;II)Lnet/minecraft/world/level/chunk/ChunkAccess;",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState terrainforge$writeGeneratedBlock(@NotNull LevelChunkSection section,
			int x, int y, int z, @NotNull BlockState state, boolean lock) {
		return SectionWriter.writeDirect(section, x, y, z, state, true);
	}

	/**
	 * @author Arzh
	 * @reason Acquire the sections the fill touches, run it, and release them
	 * in a finally block, without the extra bookkeeping of the vanilla wrapper.
	 */
	@Overwrite
	@Nullable
	public ChunkAccess lambda$fillFromNoise$11(@NotNull ChunkAccess chunk, int cellCountY,
			@NotNull NoiseSettings settings, int minimumY, @NotNull Blender blender,
			@NotNull StructureManager structureManager, @NotNull RandomState randomState,
			int minimumCellY) {
		int topSection = chunk.getSectionIndex(cellCountY * settings.getCellHeight() - 1 + minimumY);
		int bottomSection = chunk.getSectionIndex(minimumY);
		LevelChunkSection[] sections = chunk.getSections();
		for (int index = topSection; index >= bottomSection; index--) {
			sections[index].acquire();
		}
		try {
			return this.doFill(blender, structureManager, randomState, chunk, minimumCellY, cellCountY);
		} finally {
			for (int index = topSection; index >= bottomSection; index--) {
				sections[index].release();
			}
		}
	}
}
