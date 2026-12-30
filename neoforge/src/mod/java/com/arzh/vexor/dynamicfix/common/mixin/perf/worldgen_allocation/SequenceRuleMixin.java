package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

/**
 * First matching rule wins, walked by index so the hot worldgen path does
 * not allocate an iterator per position.
 */
@Mixin(value = SurfaceRules.SequenceRule.class, priority = 100)
public class SequenceRuleMixin {
    @Shadow
    @Final
    private List<SurfaceRules.SurfaceRule> rules;

    @Overwrite
    public BlockState tryApply(int x, int y, int z) {
        for (int index = 0, count = rules.size(); index < count; index++) {
            BlockState result = rules.get(index).tryApply(x, y, z);
            if (result != null) {
                return result;
            }
        }
        return null;
    }
}
