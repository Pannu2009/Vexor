package com.arzh.vexor.terrainforge.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.material.MaterialRuleList;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(MaterialRuleList.class)
public abstract class MaterialRuleListMixin {
	@Shadow
	@Final
	private List<NoiseChunk.BlockStateFiller> materialRuleList;

	/**
	 * @author Arzh
	 * @reason Walk the rule list by index so evaluating surface rules for a
	 * position allocates no iterator; first non-null result wins, as vanilla.
	 */
	@Overwrite
	@Nullable
	public BlockState calculate(DensityFunction.FunctionContext pos) {
		List<NoiseChunk.BlockStateFiller> rules = this.materialRuleList;
		for (int index = 0, count = rules.size(); index < count; index++) {
			BlockState result = rules.get(index).calculate(pos);
			if (result != null) {
				return result;
			}
		}
		return null;
	}
}
