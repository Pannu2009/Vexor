package com.arzh.vexor.ticktrim;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;

import java.util.Map;

/**
 * Force-loaded chunks on NeoForge: the vanilla forced set plus every chunk
 * held by block/entity force-load tickets, ticking or not.
 */
public class NeoForgeChunkSource implements TickTrim.ForcedChunkSource {

    @Override
    public LongSet forcedChunks(ServerLevel level) {
        LongSet chunks = new LongOpenHashSet(level.getForcedChunks());
        ForcedChunksSavedData data =
                level.getDataStorage().get(ForcedChunksSavedData.factory(), "chunks");
        if (data != null) {
            collect(chunks, data.getBlockForcedChunks());
            collect(chunks, data.getEntityForcedChunks());
        }
        return chunks;
    }

    private static void collect(LongSet into, ForcedChunkManager.TicketTracker<?> tracker) {
        addTicketChunks(into, tracker.getChunks());
        addTicketChunks(into, tracker.getTickingChunks());
    }

    private static void addTicketChunks(LongSet into, Map<?, LongSet> tickets) {
        for (LongSet held : tickets.values()) {
            into.addAll(held);
        }
    }
}
