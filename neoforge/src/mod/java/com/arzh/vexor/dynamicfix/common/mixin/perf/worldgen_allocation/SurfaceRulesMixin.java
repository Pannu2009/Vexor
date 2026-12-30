package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import net.minecraft.world.level.levelgen.SurfaceRules;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Lazy surface conditions evaluate directly instead of caching through the
 * shared condition object.
 */
@Mixin(targets = {
        "net/minecraft/world/level/levelgen/SurfaceRules$BiomeConditionSource$1BiomeCondition",
        "net/minecraft/world/level/levelgen/SurfaceRules$StoneDepthCheck$1StoneDepthCondition",
        "net/minecraft/world/level/levelgen/SurfaceRules$VerticalGradientConditionSource$1VerticalGradientCondition",
        "net/minecraft/world/level/levelgen/SurfaceRules$WaterConditionSource$1WaterCondition",
        "net/minecraft/world/level/levelgen/SurfaceRules$YConditionSource$1YCondition",
})
public abstract class SurfaceRulesMixin extends SurfaceRules.LazyCondition {
    protected SurfaceRulesMixin(SurfaceRules.Context context) {
        super(context);
    }

    @Override
    public boolean test() {
        return this.compute();
    }
}
