package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.apache.commons.lang3.tuple.Pair;

/** Implemented on the server to expose where the initial spawn ticket sits. */
public interface ISpawnTrackingMinecraftServer {
    Pair<ResourceKey<Level>, ChunkPos> dynamicfix$getInitialStartTicketLocation();
}
