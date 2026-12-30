package com.arzh.vexor.dynamicfix.common.mixin.perf.faster_biome_lookups;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Answers noise-biome queries from an already loaded chunk when possible;
 * the status-keyed cache lookup would otherwise miss FULL chunks.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin implements LevelReader {
    @Shadow
    public abstract ServerChunkCache getChunkSource();

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        ServerChunkCache chunks = this.getChunkSource();
        int chunkX = QuartPos.toSection(quartX);
        int chunkZ = QuartPos.toSection(quartZ);
        LevelChunk loaded = chunks.getChunkNow(chunkX, chunkZ);
        if (loaded != null) {
            return loaded.getNoiseBiome(quartX, quartY, quartZ);
        }
        ChunkAccess partial = chunks.getChunk(chunkX, chunkZ, ChunkStatus.BIOMES, false);
        return partial != null
                ? partial.getNoiseBiome(quartX, quartY, quartZ)
                : this.getUncachedNoiseBiome(quartX, quartY, quartZ);
    }
}
