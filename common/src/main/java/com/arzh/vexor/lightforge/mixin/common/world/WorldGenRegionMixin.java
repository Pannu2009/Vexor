package com.arzh.vexor.lightforge.mixin.common.world;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.light.SectionLightData;
import com.arzh.vexor.lightforge.common.util.WorldUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin implements WorldGenLevel {

    @Shadow
    public abstract ChunkAccess getChunk(int chunkX, int chunkZ);

    @Override
    public int getBrightness(LightLayer lightLayer, BlockPos pos) {
        ChunkAccess chunk = getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (!(chunk instanceof ExtendedChunk extended)) {
            return 0;
        }
        SectionLightData[] nibbles = lightLayer == LightLayer.SKY
                ? extended.getSkyNibbles() : extended.getBlockNibbles();
        if (nibbles == null) {
            return 0;
        }
        int index = (pos.getY() >> 4) - WorldUtil.getMinLightSection(chunk);
        if (index >= nibbles.length) {
            return lightLayer == LightLayer.SKY ? 15 : 0;
        }
        if (index < 0 || nibbles[index] == null) {
            return 0;
        }
        return nibbles[index].getVisible(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int subtract) {
        int sky = getBrightness(LightLayer.SKY, pos) - subtract;
        int block = getBrightness(LightLayer.BLOCK, pos);
        return Math.max(block, sky);
    }
}
