package com.arzh.vexor.dynamicfix.world.gen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;

/**
 * A vertical slice of one chunk column, snapshotted into a flat array for
 * surface building. Reads hit the array; writes go to both the array and
 * the owning section directly, skipping the chunk-level bookkeeping that
 * surface generation does not need, while still updating the two worldgen
 * heightmaps when a change crosses their thresholds and flagging fluid
 * blocks for post-processing.
 */
public class PrefetchingBlockColumn implements BlockColumn {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState VOID_AIR = Blocks.VOID_AIR.defaultBlockState();
    private static final int SECTION_HEIGHT = 16;

    private final BlockState[] column;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    private ChunkAccess chunk;
    private LevelChunkSection[] sections;
    private int minY;
    private int localX;
    private int localZ;

    public PrefetchingBlockColumn(int height) {
        this.column = new BlockState[height];
    }

    public int getExpectedHeight() {
        return column.length;
    }

    public void prefetch(ChunkAccess chunk, int localX, int localZ) {
        if (chunk.getHeight() != column.length) {
            throw new IllegalStateException();
        }
        this.chunk = chunk;
        this.sections = chunk.getSections();
        this.minY = chunk.getMinBuildHeight();
        this.localX = localX;
        this.localZ = localZ;

        int offset = 0;
        for (LevelChunkSection section : sections) {
            if (section.hasOnlyAir()) {
                Arrays.fill(column, offset, offset + SECTION_HEIGHT, AIR);
            } else {
                var states = section.getStates();
                for (int y = 0; y < SECTION_HEIGHT; y++) {
                    column[offset + y] = states.get(localX, y, localZ);
                }
            }
            offset += SECTION_HEIGHT;
        }
    }

    public void dispose() {
        chunk = null;
        sections = null;
    }

    @Override
    public BlockState getBlock(int y) {
        int index = y - minY;
        return index >= 0 && index < column.length ? column[index] : VOID_AIR;
    }

    @Override
    public void setBlock(int y, BlockState state) {
        int index = y - minY;
        if (index < 0 || index >= column.length) {
            return;
        }
        BlockState previous = column[index];
        if (previous == state) {
            return;
        }
        column[index] = state;
        sections[index >> 4].setBlockState(localX, y & 15, localZ, state, false);
        if (!state.getFluidState().isEmpty()) {
            cursor.set(SectionPos.sectionToBlockCoord(chunk.getPos().x, localX),
                    y,
                    SectionPos.sectionToBlockCoord(chunk.getPos().z, localZ));
            chunk.markPosForPostprocessing(cursor);
        }
        if (previous.isAir() != state.isAir()) {
            updateHeightmap(Heightmap.Types.WORLD_SURFACE_WG, y, state);
        }
        if (previous.blocksMotion() != state.blocksMotion()) {
            updateHeightmap(Heightmap.Types.OCEAN_FLOOR_WG, y, state);
        }
    }

    private void updateHeightmap(Heightmap.Types type, int y, BlockState state) {
        chunk.getOrCreateHeightmapUnprimed(type).update(localX, y, localZ, state);
    }
}
