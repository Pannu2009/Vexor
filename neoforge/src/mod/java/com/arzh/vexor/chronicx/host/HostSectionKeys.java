package com.arzh.vexor.chronicx.host;

import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.pipeline.SectionCoord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/**
 * Conversions between Minecraft section/block coordinates and the
 * game-free ChronicX host/pipeline coordinates. Pure arithmetic; the
 * three ChronicX section types ({@link SectionKey} host core,
 * {@link SectionCoord} pipeline, visibility SectionPos) all carry the
 * same integer triple.
 *
 * <p>Author: ChronicX host wiring lane A, 2026-12-28. Own code.
 */
public final class HostSectionKeys {

    private HostSectionKeys() {
    }

    public static SectionKey ofBlock(BlockPos pos) {
        return SectionKey.ofBlock(pos.getX(), pos.getY(), pos.getZ());
    }

    public static SectionKey ofBlock(int blockX, int blockY, int blockZ) {
        return SectionKey.ofBlock(blockX, blockY, blockZ);
    }

    public static SectionKey ofSectionPos(SectionPos pos) {
        return new SectionKey(pos.x(), pos.y(), pos.z());
    }

    public static SectionPos toSectionPos(SectionKey key) {
        return SectionPos.of(key.x(), key.y(), key.z());
    }

    public static SectionCoord toCoord(SectionKey key) {
        return HostRuntime.toCoord(key);
    }

    public static SectionKey toKey(SectionCoord coord) {
        return HostRuntime.toKey(coord);
    }

    /** Section containing a world-space point (camera position). */
    public static SectionKey ofPoint(double x, double y, double z) {
        return new SectionKey(
                Math.floorDiv((int) Math.floor(x), SectionKey.SIZE),
                Math.floorDiv((int) Math.floor(y), SectionKey.SIZE),
                Math.floorDiv((int) Math.floor(z), SectionKey.SIZE));
    }
}
