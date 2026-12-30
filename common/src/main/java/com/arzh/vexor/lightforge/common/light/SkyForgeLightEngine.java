package com.arzh.vexor.lightforge.common.light;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class SkyForgeLightEngine extends ForgeLightEngine {

    public SkyForgeLightEngine(Level world) {
        super(true, world);
    }

    @Override
    protected SectionLightData[] nibblesOn(ChunkAccess chunk) {
        return ((ExtendedChunk) chunk).getSkyNibbles();
    }

    @Override
    protected void storeNibbles(ChunkAccess chunk, SectionLightData[] nibbles) {
        ((ExtendedChunk) chunk).setSkyNibbles(nibbles);
    }

    @Override
    protected boolean[] emptinessOn(ChunkAccess chunk) {
        return ((ExtendedChunk) chunk).getSkyEmptinessMap();
    }

    @Override
    protected void storeEmptiness(ChunkAccess chunk, boolean[] map) {
        ((ExtendedChunk) chunk).setSkyEmptinessMap(map);
    }

    @Override
    protected void lightChunkInternal(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        SectionLightData[] nibbles = ensureNibbles(chunk);
        for (SectionLightData nibble : nibbles) {
            nibble.setNull();
        }
        // The section above the world is open sky.
        nibbles[this.maxLightSection - this.minLightSection].setFull();

        LevelChunkSection[] allSections = chunk.getSections();
        for (int i = 0; i < allSections.length; ++i) {
            if (allSections[i] != null && !allSections[i].hasOnlyAir()) {
                nibbles[(this.minSection + i) - this.minLightSection].setZero();
            }
        }

        int baseX = pos.x << 4;
        int baseZ = pos.z << 4;
        int topY = (this.maxSection << 4) + 15;
        int bottomY = this.minSection << 4;
        LevelChunkSection[] sections = chunk.getSections();

        for (int z = 0; z < 16; ++z) {
            for (int x = 0; x < 16; ++x) {
                int level = 15;
                for (int y = topY; y >= bottomY; --y) {
                    int sectionIndex = (y >> 4) - this.minSection;
                    LevelChunkSection section = sections[sectionIndex];
                    BlockState state = section == null || section.hasOnlyAir()
                            ? AIR : section.getBlockState(x, y & 15, z);
                    int candidate = contribution(level, Direction.DOWN, state,
                            baseX + x, y, baseZ + z);
                    if (candidate < 0) {
                        candidate = 0;
                    }
                    if (candidate > 0) {
                        if (setLight(baseX + x, y, baseZ + z, candidate)) {
                            queueIncrease(baseX + x, y, baseZ + z);
                        }
                    }
                    level = candidate;
                    if (level == 0) {
                        break;
                    }
                }
            }
        }
        processQueues();
    }
}
