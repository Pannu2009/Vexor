package com.arzh.vexor.lightforge.mixin.common.chunk;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.light.SectionLightData;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ImposterProtoChunk.class)
public abstract class ImposterProtoChunkMixin extends ProtoChunk implements ExtendedChunk {

    protected ImposterProtoChunkMixin(ChunkPos pos, UpgradeData upgradeData,
                                      LevelHeightAccessor heightAccessor, Registry<Biome> registry,
                                      BlendingData blendingData) {
        super(pos, upgradeData, heightAccessor, registry, blendingData);
    }

    @Final
    @Shadow
    private LevelChunk wrapped;

    @Override
    public SectionLightData[] getBlockNibbles() {
        return ((ExtendedChunk) this.wrapped).getBlockNibbles();
    }

    @Override
    public void setBlockNibbles(SectionLightData[] nibbles) {
        ((ExtendedChunk) this.wrapped).setBlockNibbles(nibbles);
    }

    @Override
    public SectionLightData[] getSkyNibbles() {
        return ((ExtendedChunk) this.wrapped).getSkyNibbles();
    }

    @Override
    public void setSkyNibbles(SectionLightData[] nibbles) {
        ((ExtendedChunk) this.wrapped).setSkyNibbles(nibbles);
    }

    @Override
    public boolean[] getSkyEmptinessMap() {
        return ((ExtendedChunk) this.wrapped).getSkyEmptinessMap();
    }

    @Override
    public void setSkyEmptinessMap(boolean[] emptinessMap) {
        ((ExtendedChunk) this.wrapped).setSkyEmptinessMap(emptinessMap);
    }

    @Override
    public boolean[] getBlockEmptinessMap() {
        return ((ExtendedChunk) this.wrapped).getBlockEmptinessMap();
    }

    @Override
    public void setBlockEmptinessMap(boolean[] emptinessMap) {
        ((ExtendedChunk) this.wrapped).setBlockEmptinessMap(emptinessMap);
    }
}
