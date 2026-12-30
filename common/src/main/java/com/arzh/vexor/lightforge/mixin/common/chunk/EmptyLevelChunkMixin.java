package com.arzh.vexor.lightforge.mixin.common.chunk;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.light.ForgeLightEngine;
import com.arzh.vexor.lightforge.common.light.SectionLightData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EmptyLevelChunk.class)
public abstract class EmptyLevelChunkMixin extends LevelChunk implements ExtendedChunk {

    protected EmptyLevelChunkMixin(Level level, ChunkPos pos) {
        super(level, pos);
    }

    @Unique
    private SectionLightData[] lightforge$emptyNibbles;

    @Unique
    private boolean[] lightforge$emptyMap;

    @Unique
    private SectionLightData[] lightforge$empty() {
        if (this.lightforge$emptyNibbles == null) {
            this.lightforge$emptyNibbles = ForgeLightEngine.getFilledEmptyLight(this);
        }
        return this.lightforge$emptyNibbles;
    }

    @Unique
    private boolean[] lightforge$map() {
        if (this.lightforge$emptyMap == null) {
            this.lightforge$emptyMap = ForgeLightEngine.emptinessMapFor(this, this);
        }
        return this.lightforge$emptyMap;
    }

    @Override
    public SectionLightData[] getBlockNibbles() {
        return lightforge$empty();
    }

    @Override
    public void setBlockNibbles(SectionLightData[] nibbles) {
    }

    @Override
    public SectionLightData[] getSkyNibbles() {
        return lightforge$empty();
    }

    @Override
    public void setSkyNibbles(SectionLightData[] nibbles) {
    }

    @Override
    public boolean[] getSkyEmptinessMap() {
        return lightforge$map();
    }

    @Override
    public void setSkyEmptinessMap(boolean[] emptinessMap) {
    }

    @Override
    public boolean[] getBlockEmptinessMap() {
        return lightforge$map();
    }

    @Override
    public void setBlockEmptinessMap(boolean[] emptinessMap) {
    }
}
