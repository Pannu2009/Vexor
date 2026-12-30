package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;

/** Implemented by chunk generators that can cache stronghold positions on disk. */
public interface IChunkGenerator {
    void dynamicfix$setStrongholdCachePath(Path cachePath, MinecraftServer server);
}
