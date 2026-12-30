package com.arzh.vexor.lightforge.common.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

public final class CoordinateUtils {

    private CoordinateUtils() {
    }

    public static int getNeighbourMappedIndex(int dx, int dz, int radius) {
        int width = 2 * radius + 1;
        return (dz + radius) * width + (dx + radius);
    }

    public static long getChunkKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFF_FFFFL);
    }

    public static long getChunkKey(BlockPos pos) {
        return getChunkKey(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static long getChunkKey(Entity entity) {
        return getChunkKey(entity.blockPosition());
    }

    public static long getChunkKey(ChunkPos pos) {
        return getChunkKey(pos.x, pos.z);
    }

    public static long getChunkKey(SectionPos pos) {
        return getChunkKey(pos.getX(), pos.getZ());
    }

    public static int getChunkX(long chunkKey) {
        return (int) (chunkKey >> 32);
    }

    public static int getChunkZ(long chunkKey) {
        return (int) chunkKey;
    }

    public static int getChunkCoordinate(double blockCoordinate) {
        return ((int) Math.floor(blockCoordinate)) >> 4;
    }

    public static long getChunkSectionKey(int x, int y, int z) {
        return ((long) (x & 0x3F_FFFF) << 42)
                | ((long) (z & 0x3F_FFFF) << 20)
                | (y & 0xF_FFFFL);
    }

    public static long getChunkSectionKey(SectionPos pos) {
        return getChunkSectionKey(pos.getX(), pos.getY(), pos.getZ());
    }

    public static long getChunkSectionKey(ChunkPos pos, int y) {
        return getChunkSectionKey(pos.x, y, pos.z);
    }

    public static long getChunkSectionKey(BlockPos pos) {
        return getChunkSectionKey(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
    }

    public static long getChunkSectionKey(Entity entity) {
        return getChunkSectionKey(entity.blockPosition());
    }

    public static int getChunkSectionX(long key) {
        return (int) (key >> 42);
    }

    public static int getChunkSectionY(long key) {
        return (int) ((key << 44) >> 44);
    }

    public static int getChunkSectionZ(long key) {
        return (int) ((key << 22) >> 42);
    }

    public static int getBlockCoordinate(double blockCoordinate) {
        return (int) Math.floor(blockCoordinate);
    }

    public static long getBlockKey(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    public static long getBlockKey(BlockPos pos) {
        return pos.asLong();
    }

    public static long getBlockKey(Entity entity) {
        return entity.blockPosition().asLong();
    }
}
