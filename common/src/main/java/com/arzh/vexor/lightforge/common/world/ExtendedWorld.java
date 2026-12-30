package com.arzh.vexor.lightforge.common.world;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

public interface ExtendedWorld {

    LevelChunk getChunkAtImmediately(int chunkX, int chunkZ);

    ChunkAccess getAnyChunkImmediately(int chunkX, int chunkZ);
}
