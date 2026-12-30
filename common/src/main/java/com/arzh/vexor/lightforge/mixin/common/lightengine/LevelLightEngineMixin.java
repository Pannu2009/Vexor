package com.arzh.vexor.lightforge.mixin.common.lightengine;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.light.ForgeLightEngine;
import com.arzh.vexor.lightforge.common.light.ForgeLightInterface;
import com.arzh.vexor.lightforge.common.light.ForgeLightLightingProvider;
import com.arzh.vexor.lightforge.common.light.SectionLightData;
import com.arzh.vexor.lightforge.common.util.CoordinateUtils;
import com.arzh.vexor.lightforge.common.util.WorldUtil;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LightEventListener;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelLightEngine.class)
public abstract class LevelLightEngineMixin implements LightEventListener, ForgeLightLightingProvider {

    @Unique
    protected ForgeLightInterface lightforge$engine;

    @Unique
    protected final Long2ObjectOpenHashMap<SectionLightData[]> lightforge$blockLightMap =
            new Long2ObjectOpenHashMap<>();

    @Unique
    protected final Long2ObjectOpenHashMap<SectionLightData[]> lightforge$skyLightMap =
            new Long2ObjectOpenHashMap<>();

    @Inject(method = "<init>", at = @At("TAIL"))
    public void construct(LightChunkGetter chunkProvider, boolean hasBlockLight,
                          boolean hasSkyLight, CallbackInfo ci) {
        this.lightforge$engine = new ForgeLightInterface(chunkProvider, hasSkyLight, hasBlockLight,
                (LevelLightEngine) (Object) this);
    }

    @Override
    public final ForgeLightInterface getLightEngine() {
        return this.lightforge$engine;
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public void checkBlock(BlockPos pos) {
        this.lightforge$engine.checkBlock(pos);
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public boolean hasLightWork() {
        return this.lightforge$engine.hasLightWork();
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public int runLightUpdates() {
        return this.lightforge$engine.runLightUpdates();
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public void updateSectionStatus(SectionPos pos, boolean notReady) {
        this.lightforge$engine.updateSectionStatus(pos, notReady);
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public void setLightEnabled(ChunkPos pos, boolean lightEnabled) {
        this.lightforge$engine.setLightEnabled(pos, lightEnabled);
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public void propagateLightSources(ChunkPos pos) {
        this.lightforge$engine.propagateLightSources(pos);
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public LayerLightEventListener getLayerListener(LightLayer lightType) {
        return lightType == LightLayer.SKY
                ? this.lightforge$engine.getSkyReader()
                : this.lightforge$engine.getBlockReader();
    }

    /**
     * @author LightForge
     * @reason Section data is stored on the chunk instead of vanilla storage.
     */
    @Overwrite
    public void queueSectionData(LightLayer lightType, SectionPos pos, @Nullable DataLayer nibble) {
        clientUpdateLight(lightType, pos, nibble, false);
    }

    /**
     * @author LightForge
     * @reason Reports replacement-engine section state.
     */
    @Overwrite
    public String getDebugData(LightLayer lightType, SectionPos pos) {
        boolean present = lightType == LightLayer.SKY
                ? this.lightforge$engine.hasSectionSkyLight(pos)
                : this.lightforge$engine.hasSectionBlockLight(pos);
        return present ? "lightforge: stored" : "lightforge: absent";
    }

    /**
     * @author LightForge
     * @reason Reports replacement-engine section state.
     */
    @Overwrite
    public LayerLightSectionStorage.SectionType getDebugSectionType(LightLayer lightLayer,
                                                                     SectionPos sectionPos) {
        boolean present = lightLayer == LightLayer.SKY
                ? this.lightforge$engine.hasSectionSkyLight(sectionPos)
                : this.lightforge$engine.hasSectionBlockLight(sectionPos);
        return present ? LayerLightSectionStorage.SectionType.LIGHT_AND_DATA
                : LayerLightSectionStorage.SectionType.EMPTY;
    }

    /**
     * @author LightForge
     * @reason Client light retention is handled by the replacement store.
     */
    @Overwrite
    public void retainData(ChunkPos pos, boolean retainData) {
        if (!retainData) {
            clientRemoveLightData(pos);
        }
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public int getRawBrightness(BlockPos pos, int ambientDarkness) {
        return this.lightforge$engine.getRawBrightness(pos, ambientDarkness);
    }

    /**
     * @author LightForge
     * @reason Delegates to the replacement engine.
     */
    @Overwrite
    public boolean lightOnInSection(SectionPos pos) {
        return this.lightforge$engine.hasSectionSkyLight(pos)
                || this.lightforge$engine.hasSectionBlockLight(pos);
    }

    @Unique
    private Long2ObjectOpenHashMap<SectionLightData[]> lightforge$mapFor(LightLayer type) {
        return type == LightLayer.SKY ? this.lightforge$skyLightMap : this.lightforge$blockLightMap;
    }

    @Override
    public void clientUpdateLight(LightLayer lightType, SectionPos pos,
                                  @Nullable DataLayer nibble, boolean trustEdges) {
        long key = CoordinateUtils.getChunkKey(pos.getX(), pos.getZ());
        int total = WorldUtil.getTotalLightSections(this.lightforge$engine.getWorld());
        int index = pos.getY() - WorldUtil.getMinLightSection(this.lightforge$engine.getWorld());
        if (index < 0 || index >= total) {
            return;
        }
        SectionLightData[] stored = lightforge$mapFor(lightType)
                .computeIfAbsent(key, k -> ForgeLightEngine.getFilledEmptyLight(
                        this.lightforge$engine.getWorld()));
        stored[index] = SectionLightData.fromVanilla(nibble);

        ChunkAccess chunk = this.lightforge$engine.getAnyChunkNow(pos.getX(), pos.getZ());
        if (chunk instanceof ExtendedChunk extended) {
            SectionLightData[] target = lightType == LightLayer.SKY
                    ? extended.getSkyNibbles() : extended.getBlockNibbles();
            if (target == null || target.length != total) {
                target = ForgeLightEngine.getFilledEmptyLight(this.lightforge$engine.getWorld());
                if (lightType == LightLayer.SKY) {
                    extended.setSkyNibbles(target);
                } else {
                    extended.setBlockNibbles(target);
                }
            }
            target[index] = stored[index];
            if (trustEdges) {
                if (lightType == LightLayer.SKY) {
                    this.lightforge$engine.checkSkyEdges(pos.getX(), pos.getZ());
                } else {
                    this.lightforge$engine.checkBlockEdges(pos.getX(), pos.getZ());
                }
            }
        }
    }

    @Override
    public void clientRemoveLightData(ChunkPos chunkPos) {
        long key = CoordinateUtils.getChunkKey(chunkPos);
        this.lightforge$blockLightMap.remove(key);
        this.lightforge$skyLightMap.remove(key);
        this.lightforge$engine.removeChunkTasks(chunkPos);
        ChunkAccess chunk = this.lightforge$engine.getAnyChunkNow(chunkPos.x, chunkPos.z);
        if (chunk instanceof ExtendedChunk extended) {
            extended.setBlockNibbles(ForgeLightEngine.getFilledEmptyLight(
                    this.lightforge$engine.getWorld()));
            extended.setSkyNibbles(ForgeLightEngine.getFilledEmptyLight(
                    this.lightforge$engine.getWorld()));
        }
    }

    @Override
    public void clientChunkLoad(ChunkPos pos, LevelChunk chunk) {
        long key = CoordinateUtils.getChunkKey(pos);
        ExtendedChunk extended = (ExtendedChunk) chunk;
        SectionLightData[] block = this.lightforge$blockLightMap.get(key);
        if (block != null) {
            extended.setBlockNibbles(block);
        }
        SectionLightData[] sky = this.lightforge$skyLightMap.get(key);
        if (sky != null) {
            extended.setSkyNibbles(sky);
        }
        this.lightforge$engine.forceLoadInChunk(chunk, null);
        chunk.setLightCorrect(true);
    }
}
