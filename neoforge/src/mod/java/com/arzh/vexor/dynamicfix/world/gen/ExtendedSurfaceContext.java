package com.arzh.vexor.dynamicfix.world.gen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Carries the set of biomes known to occur near the chunk being surfaced,
 * so surface-rule evaluation can skip rules for biomes that cannot appear.
 * The set is published per worldgen thread before surface building starts.
 */
public interface ExtendedSurfaceContext {
    ThreadLocal<Set<ResourceKey<Biome>>> COMPUTED_POSSIBLE_BIOMES = new ThreadLocal<>();

    @Nullable
    Set<ResourceKey<Biome>> dynamicfix$getPossibleBiomes();

    void dynamicfix$applyPossibleBiomes();
}
