package com.arzh.vexor.dynamicfix.duck.release_protochunks;

import net.minecraft.world.level.ChunkPos;

import java.util.concurrent.Executor;

/** Hooks for releasing proto-chunks whose holders have gone away. */
public interface ISuspendedHolderTrackingChunkMap {
    void dynamicfix$markForSuspensionCheck(ChunkPos pos);

    Executor dynamicfix$getMainThreadExecutor();
}
