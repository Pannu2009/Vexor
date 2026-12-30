package com.arzh.vexor.lightforge.mixin.common.world;

import com.arzh.vexor.lightforge.common.world.ExtendedWorld;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.function.Supplier;

@Mixin(ServerLevel.class)
public abstract class ServerWorldMixin extends Level implements WorldGenLevel, ExtendedWorld {

    @Shadow
    @Final
    private ServerChunkCache chunkSource;

    protected ServerWorldMixin(WritableLevelData levelData, ResourceKey<Level> dimension,
                               RegistryAccess registryAccess, Holder<DimensionType> dimensionType,
                               Supplier<ProfilerFiller> profiler, boolean isClientSide,
                               boolean isDebug, long biomeZoomSeed, int maxChainedNeighborUpdates) {
        super(levelData, dimension, registryAccess, dimensionType, profiler,
                isClientSide, isDebug, biomeZoomSeed, maxChainedNeighborUpdates);
    }

    @Override
    public final LevelChunk getChunkAtImmediately(int chunkX, int chunkZ) {
        ChunkHolder holder = this.chunkSource.chunkMap
                .getUpdatingChunkIfPresent(ChunkPos.asLong(chunkX, chunkZ));
        if (holder == null) {
            return null;
        }
        var result = holder.getFullChunkFuture().getNow(null);
        ChunkAccess chunk = result == null ? null : result.orElse(null);
        return chunk instanceof LevelChunk levelChunk ? levelChunk : null;
    }

    @Override
    public final ChunkAccess getAnyChunkImmediately(int chunkX, int chunkZ) {
        ChunkHolder holder = this.chunkSource.chunkMap
                .getUpdatingChunkIfPresent(ChunkPos.asLong(chunkX, chunkZ));
        if (holder == null) {
            return null;
        }
        var ticking = holder.getTickingChunkFuture().getNow(null);
        ChunkAccess chunk = ticking == null ? null : ticking.orElse(null);
        return chunk != null ? chunk : getChunkAtImmediately(chunkX, chunkZ);
    }
}
