package com.arzh.vexor.dynamicfix.common.mixin.perf.optimize_surface_rules;

import com.arzh.vexor.dynamicfix.world.gen.ExtendedSurfaceContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.SurfaceRules;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Set;

/**
 * Short-circuits biome conditions when the chunk's possible biomes already
 * decide the answer for every position.
 */
@Mixin(SurfaceRules.BiomeConditionSource.class)
public class BiomeConditionSourceMixin {
    @Shadow
    @Final
    public List<ResourceKey<Biome>> biomes;

    @Inject(method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)Lnet/minecraft/world/level/levelgen/SurfaceRules$Condition;",
            at = @At("HEAD"), cancellable = true)
    private void dynamicfix$decideEarly(SurfaceRules.Context context,
                                          CallbackInfoReturnable<SurfaceRules.Condition> cir) {
        Set<ResourceKey<Biome>> possible =
                ((ExtendedSurfaceContext) (Object) context).dynamicfix$getPossibleBiomes();
        if (possible == null) {
            return;
        }
        if (this.dynamicfix$neverMatches(possible)) {
            cir.setReturnValue(() -> false);
        } else if (this.dynamicfix$matchesEverywhere(possible)) {
            cir.setReturnValue(() -> true);
        }
    }

    @Unique
    private boolean dynamicfix$neverMatches(Set<ResourceKey<Biome>> possibleInChunk) {
        for (ResourceKey<Biome> wanted : this.biomes) {
            if (possibleInChunk.contains(wanted)) {
                return false;
            }
        }
        return true;
    }

    @Unique
    private boolean dynamicfix$matchesEverywhere(Set<ResourceKey<Biome>> possibleInChunk) {
        return this.biomes.containsAll(possibleInChunk);
    }
}
