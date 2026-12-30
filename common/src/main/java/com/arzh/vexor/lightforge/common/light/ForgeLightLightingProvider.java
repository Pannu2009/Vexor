package com.arzh.vexor.lightforge.common.light;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;

public interface ForgeLightLightingProvider {

    ForgeLightInterface getLightEngine();

    void clientUpdateLight(LightLayer lightType, SectionPos pos, DataLayer nibble, boolean trustEdges);

    void clientRemoveLightData(ChunkPos chunkPos);

    void clientChunkLoad(ChunkPos pos, LevelChunk chunk);
}
