package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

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

/** First matching material rule wins, without stream/iterator allocation. */
@Mixin(value = MaterialRuleList.class, priority = 100)
public class MaterialRuleListMixin {
    @Shadow
    @Final
    private List<NoiseChunk.BlockStateFiller> materialRuleList;

    /**
     * @author Vexor DynamicFix
     * @reason Allocation-free indexed scan with identical first-match semantics.
     */
    @Overwrite
    @Nullable
    public BlockState calculate(DensityFunction.FunctionContext context) {
        List<NoiseChunk.BlockStateFiller> rules = this.materialRuleList;
        for (int i = 0, count = rules.size(); i < count; i++) {
            BlockState state = rules.get(i).calculate(context);
            if (state != null) {
                return state;
            }
        }
        return null;
    }
}
