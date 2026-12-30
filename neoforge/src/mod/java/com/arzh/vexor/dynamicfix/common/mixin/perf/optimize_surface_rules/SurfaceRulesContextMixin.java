package com.arzh.vexor.dynamicfix.common.mixin.perf.optimize_surface_rules;

import com.arzh.vexor.dynamicfix.world.gen.ExtendedSurfaceContext;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.SurfaceRules;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Holds the possible-biome set directly on the context so each biome
 * condition reads a field instead of a thread local.
 */
@Mixin(SurfaceRules.Context.class)
public class SurfaceRulesContextMixin implements ExtendedSurfaceContext {
    @Unique
    @Nullable
    private Set<ResourceKey<Biome>> dynamicfix$possibleBiomes;

    @Override
    public void dynamicfix$applyPossibleBiomes() {
        this.dynamicfix$possibleBiomes = ExtendedSurfaceContext.COMPUTED_POSSIBLE_BIOMES.get();
        ExtendedSurfaceContext.COMPUTED_POSSIBLE_BIOMES.remove();
    }

    @Override
    public @Nullable Set<ResourceKey<Biome>> dynamicfix$getPossibleBiomes() {
        return this.dynamicfix$possibleBiomes;
    }
}
