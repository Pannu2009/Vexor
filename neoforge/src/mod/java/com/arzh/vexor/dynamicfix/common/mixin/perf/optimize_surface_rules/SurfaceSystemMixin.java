package com.arzh.vexor.dynamicfix.common.mixin.perf.optimize_surface_rules;

import com.arzh.vexor.dynamicfix.world.gen.ChunkBiomeLookup;
import com.arzh.vexor.dynamicfix.world.gen.ExtendedSurfaceContext;
import com.arzh.vexor.dynamicfix.world.gen.PrefetchingBlockColumn;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Function;

/**
 * Speeds up surface building with a per-thread biome lookup and a block
 * column that prefetches each vertical slice before the rules walk it.
 */
@Mixin(value = SurfaceSystem.class, priority = 2000)
public class SurfaceSystemMixin {

    private static final ThreadLocal<ChunkBiomeLookup> DYNAMICFIX_BIOME_LOOKUP =
            ThreadLocal.withInitial(ChunkBiomeLookup::new);
    private static final ThreadLocal<PrefetchingBlockColumn> DYNAMICFIX_BLOCK_COLUMN = new ThreadLocal<>();

    @ModifyArg(method = "buildSurface",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;<init>(Lnet/minecraft/world/level/levelgen/SurfaceSystem;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/NoiseChunk;Ljava/util/function/Function;Lnet/minecraft/core/Registry;Lnet/minecraft/world/level/levelgen/WorldGenerationContext;)V"),
            index = 4)
    private Function<BlockPos, Holder<Biome>> dynamicfix$chooseBiomeGetter(
            Function<BlockPos, Holder<Biome>> vanillaGetter,
            @Local(ordinal = 0, argsOnly = true) BiomeManager manager,
            @Local(ordinal = 0, argsOnly = true) ChunkAccess chunk,
            @Share("chunkBiomeLookup") LocalRef<ChunkBiomeLookup> sharedLookup) {
        // A modded BiomeManager may blur biomes differently from vanilla, so
        // the fast path is only safe for the exact vanilla class.
        if (manager.getClass() != BiomeManager.class) {
            sharedLookup.set(null);
            return vanillaGetter;
        }
        ChunkBiomeLookup lookup = DYNAMICFIX_BIOME_LOOKUP.get();
        BiomeManagerAccessor accessor = (BiomeManagerAccessor) manager;
        lookup.prepare(accessor.dynamicfix$getBiomeSource(), accessor.dynamicfix$getZoomSeed(), chunk, manager);
        sharedLookup.set(lookup);
        return lookup;
    }

    @Inject(method = "buildSurface",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$RuleSource;apply(Ljava/lang/Object;)Ljava/lang/Object;",
                    ordinal = 0))
    private void dynamicfix$publishPossibleBiomes(CallbackInfo ci,
                                                  @Local(ordinal = 0) SurfaceRules.Context context) {
        ((ExtendedSurfaceContext) (Object) context).dynamicfix$applyPossibleBiomes();
    }

    @Inject(method = "buildSurface", at = @At("TAIL"))
    private void dynamicfix$releaseThreadState(RandomState randomState, BiomeManager biomeManager,
                                               Registry<Biome> biomes, boolean useLegacyRandom,
                                               WorldGenerationContext context, ChunkAccess chunk,
                                               NoiseChunk noiseChunk, SurfaceRules.RuleSource ruleSource,
                                               CallbackInfo ci) {
        DYNAMICFIX_BIOME_LOOKUP.get().dispose();
        PrefetchingBlockColumn column = DYNAMICFIX_BLOCK_COLUMN.get();
        if (column != null) {
            column.dispose();
        }
    }

    @Redirect(method = "buildSurface",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/BiomeManager;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
    private Holder<Biome> dynamicfix$lookupBiome(BiomeManager manager, BlockPos pos,
                                                 @Share("chunkBiomeLookup") LocalRef<ChunkBiomeLookup> sharedLookup) {
        ChunkBiomeLookup lookup = sharedLookup.get();
        return lookup == null ? manager.getBiome(pos) : lookup.apply(pos);
    }

    @Inject(method = "buildSurface",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;<init>(Lnet/minecraft/world/level/levelgen/SurfaceSystem;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/NoiseChunk;Ljava/util/function/Function;Lnet/minecraft/core/Registry;Lnet/minecraft/world/level/levelgen/WorldGenerationContext;)V"))
    private void dynamicfix$installPrefetchColumn(CallbackInfo ci,
                                                  @Local(ordinal = 0) LocalRef<BlockColumn> column,
                                                  @Local(ordinal = 0, argsOnly = true) ChunkAccess chunk,
                                                  @Share("prefetchColumn") LocalRef<PrefetchingBlockColumn> sharedColumn) {
        PrefetchingBlockColumn columnForThread = DYNAMICFIX_BLOCK_COLUMN.get();
        if (columnForThread == null || columnForThread.getExpectedHeight() != chunk.getHeight()) {
            columnForThread = new PrefetchingBlockColumn(chunk.getHeight());
            DYNAMICFIX_BLOCK_COLUMN.set(columnForThread);
        }
        column.set(columnForThread);
        sharedColumn.set(columnForThread);
    }

    @Inject(method = "buildSurface",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/core/BlockPos$MutableBlockPos;setZ(I)Lnet/minecraft/core/BlockPos$MutableBlockPos;",
                    ordinal = 0, shift = At.Shift.AFTER))
    private void dynamicfix$prefetchColumnSlice(RandomState randomState, BiomeManager biomeManager,
                                                Registry<Biome> biomes, boolean useLegacyRandom,
                                                WorldGenerationContext context, ChunkAccess chunk,
                                                NoiseChunk noiseChunk, SurfaceRules.RuleSource ruleSource,
                                                CallbackInfo ci,
                                                @Local(ordinal = 0) BlockColumn column,
                                                @Local(ordinal = 0) BlockPos.MutableBlockPos cursor) {
        if (column instanceof PrefetchingBlockColumn prefetching) {
            prefetching.prefetch(chunk, cursor.getX() & 15, cursor.getZ() & 15);
        }
    }
}
