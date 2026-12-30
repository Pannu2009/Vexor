package com.arzh.vexor.lightforge.mixin.common.chunk;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.light.ForgeLightEngine;
import com.arzh.vexor.lightforge.common.light.SectionLightData;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkAccess.class)
public abstract class ChunkAccessMixin implements ExtendedChunk {

    @Shadow
    protected ChunkSkyLightSources skyLightSources;

    @Unique
    private volatile SectionLightData[] lightforge$blockNibbles;

    @Unique
    private volatile SectionLightData[] lightforge$skyNibbles;

    @Unique
    private volatile boolean[] lightforge$skyEmptinessMap;

    @Unique
    private volatile boolean[] lightforge$blockEmptinessMap;

    @Override
    public SectionLightData[] getBlockNibbles() {
        return this.lightforge$blockNibbles;
    }

    @Override
    public void setBlockNibbles(SectionLightData[] nibbles) {
        this.lightforge$blockNibbles = nibbles;
    }

    @Override
    public SectionLightData[] getSkyNibbles() {
        return this.lightforge$skyNibbles;
    }

    @Override
    public void setSkyNibbles(SectionLightData[] nibbles) {
        this.lightforge$skyNibbles = nibbles;
    }

    @Override
    public boolean[] getSkyEmptinessMap() {
        return this.lightforge$skyEmptinessMap;
    }

    @Override
    public void setSkyEmptinessMap(boolean[] emptinessMap) {
        this.lightforge$skyEmptinessMap = emptinessMap;
    }

    @Override
    public boolean[] getBlockEmptinessMap() {
        return this.lightforge$blockEmptinessMap;
    }

    @Override
    public void setBlockEmptinessMap(boolean[] emptinessMap) {
        this.lightforge$blockEmptinessMap = emptinessMap;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void nullSources(ChunkPos chunkPos, UpgradeData upgradeData,
                             LevelHeightAccessor levelHeightAccessor, Registry registry,
                             long inhabitedTime, LevelChunkSection[] sections,
                             BlendingData blendingData, CallbackInfo ci) {
        this.skyLightSources = null;
        this.lightforge$blockNibbles = ForgeLightEngine.getFilledEmptyLight(levelHeightAccessor);
        this.lightforge$skyNibbles = ForgeLightEngine.getFilledEmptyLight(levelHeightAccessor);
        this.lightforge$blockEmptinessMap = ForgeLightEngine.emptinessMapFor(sections, levelHeightAccessor);
        this.lightforge$skyEmptinessMap = ForgeLightEngine.emptinessMapFor(sections, levelHeightAccessor);
    }

    @Redirect(method = "initializeLightSources",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/lighting/ChunkSkyLightSources;fillFrom(Lnet/minecraft/world/level/chunk/ChunkAccess;)V"))
    private void skipInit(ChunkSkyLightSources instance, ChunkAccess chunkAccess) {
    }
}
