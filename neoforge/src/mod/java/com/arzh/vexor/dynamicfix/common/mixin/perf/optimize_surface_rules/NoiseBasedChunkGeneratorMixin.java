package com.arzh.vexor.dynamicfix.common.mixin.perf.optimize_surface_rules;

import com.arzh.vexor.dynamicfix.chunk.ExtendedPalettedContainer;
import com.arzh.vexor.dynamicfix.world.gen.ExtendedSurfaceContext;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * Surface rules normally test every biome they might apply to. Collecting
 * the biomes actually present in the chunk and its neighbours up front lets
 * the rule evaluation skip the rest. Any failure clears the hint and the
 * vanilla path runs unchanged.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public class NoiseBasedChunkGeneratorMixin {

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/NoiseBasedChunkGenerator;buildSurface(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/WorldGenerationContext;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/core/Registry;Lnet/minecraft/world/level/levelgen/blending/Blender;)V"))
    private void dynamicfix$publishNearbyBiomes(WorldGenRegion level, StructureManager structures,
                                                RandomState random, ChunkAccess chunk, CallbackInfo ci) {
        try {
            ExtendedSurfaceContext.COMPUTED_POSSIBLE_BIOMES.set(
                    dynamicfix$biomesAround(level, chunk.getPos(), 1));
        } catch (Exception failure) {
            ExtendedSurfaceContext.COMPUTED_POSSIBLE_BIOMES.remove();
        }
    }

    @Unique
    private static Set<ResourceKey<Biome>> dynamicfix$biomesAround(WorldGenRegion region,
                                                                   ChunkPos centre, int radius) {
        Set<ResourceKey<Biome>> found = new ReferenceOpenHashSet<>();
        for (int chunkX = centre.x - radius; chunkX <= centre.x + radius; chunkX++) {
            for (int chunkZ = centre.z - radius; chunkZ <= centre.z + radius; chunkZ++) {
                for (LevelChunkSection section : region.getChunk(chunkX, chunkZ).getSections()) {
                    dynamicfix$collectSection(found, section);
                }
            }
        }
        return found;
    }

    @SuppressWarnings("unchecked")
    @Unique
    private static void dynamicfix$collectSection(Set<ResourceKey<Biome>> found, LevelChunkSection section) {
        var palette = ((ExtendedPalettedContainer<Holder<Biome>>) section.getBiomes()).dynamicfix$getPalette();
        if (palette.getSize() == 1) {
            found.add(palette.valueFor(0).unwrapKey().orElseThrow());
            return;
        }
        // getAll() visits only entries the storage actually references. Raw
        // palette iteration would also report the stale default entry left
        // behind when the container was recreated.
        section.getBiomes().getAll(holder -> found.add(holder.unwrapKey().orElseThrow()));
    }
}
