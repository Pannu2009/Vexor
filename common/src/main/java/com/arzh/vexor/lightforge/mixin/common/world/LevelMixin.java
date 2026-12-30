package com.arzh.vexor.lightforge.mixin.common.world;

import com.arzh.vexor.lightforge.common.world.ExtendedWorld;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Level.class)
public abstract class LevelMixin implements LevelAccessor, AutoCloseable, ExtendedWorld {

    @Override
    public LevelChunk getChunkAtImmediately(int chunkX, int chunkZ) {
        return null;
    }

    @Override
    public ChunkAccess getAnyChunkImmediately(int chunkX, int chunkZ) {
        return null;
    }
}
