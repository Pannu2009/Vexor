package com.arzh.vexor.lightforge.common.light;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class BlockForgeLightEngine extends ForgeLightEngine {

    public BlockForgeLightEngine(Level world) {
        super(false, world);
    }

    @Override
    protected SectionLightData[] nibblesOn(ChunkAccess chunk) {
        return ((ExtendedChunk) chunk).getBlockNibbles();
    }

    @Override
    protected void storeNibbles(ChunkAccess chunk, SectionLightData[] nibbles) {
        ((ExtendedChunk) chunk).setBlockNibbles(nibbles);
    }

    @Override
    protected boolean[] emptinessOn(ChunkAccess chunk) {
        return ((ExtendedChunk) chunk).getBlockEmptinessMap();
    }

    @Override
    protected void storeEmptiness(ChunkAccess chunk, boolean[] map) {
        ((ExtendedChunk) chunk).setBlockEmptinessMap(map);
    }

    @Override
    protected void lightChunkInternal(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        SectionLightData[] nibbles = ensureNibbles(chunk);
        for (SectionLightData nibble : nibbles) {
            nibble.setNull();
        }
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = pos.x << 4;
        int baseZ = pos.z << 4;
        for (int i = 0; i < sections.length; ++i) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            int sectionY = this.minSection + i;
            for (int y = 0; y < 16; ++y) {
                for (int z = 0; z < 16; ++z) {
                    for (int x = 0; x < 16; ++x) {
                        BlockState state = section.getBlockState(x, y, z);
                        int emission = emissionOf(state);
                        if (emission > 0) {
                            int worldY = (sectionY << 4) + y;
                            if (setLight(baseX + x, worldY, baseZ + z, emission)) {
                                queueIncrease(baseX + x, worldY, baseZ + z);
                            }
                        }
                    }
                }
            }
        }
        processQueues();
    }
}
