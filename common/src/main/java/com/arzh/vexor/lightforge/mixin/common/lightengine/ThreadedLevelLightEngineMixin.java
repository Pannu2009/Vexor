package com.arzh.vexor.lightforge.mixin.common.lightengine;

import com.arzh.vexor.lightforge.common.light.ForgeLightInterface;
import com.arzh.vexor.lightforge.common.light.ForgeLightLightingProvider;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;

@Mixin(ThreadedLevelLightEngine.class)
public abstract class ThreadedLevelLightEngineMixin extends LevelLightEngine
        implements ForgeLightLightingProvider {

    @Final
    @Shadow
    private ChunkMap chunkMap;

    @Final
    @Shadow
    private static Logger LOGGER;

    protected ThreadedLevelLightEngineMixin(LightChunkGetter chunkProvider,
                                            boolean hasBlockLight, boolean hasSkyLight) {
        super(chunkProvider, hasBlockLight, hasSkyLight);
    }

    @Shadow
    public abstract void tryScheduleUpdate();

    @Unique
    private ForgeLightInterface lightforge$engine() {
        return ((ForgeLightLightingProvider) (Object) this).getLightEngine();
    }

    /**
     * @author LightForge
     * @reason Queues work on the replacement engine.
     */
    @Overwrite
    public void checkBlock(BlockPos pos) {
        lightforge$engine().checkBlock(pos);
        lightforge$engine().propagateChanges();
        tryScheduleUpdate();
    }

    /**
     * @author LightForge
     * @reason Chunk status is tracked by the replacement engine.
     */
    @Overwrite
    public void updateChunkStatus(ChunkPos pos) {
    }

    /**
     * @author LightForge
     * @reason Queues work on the replacement engine.
     */
    @Overwrite
    public void updateSectionStatus(SectionPos pos, boolean notReady) {
        lightforge$engine().updateSectionStatus(pos, notReady);
        lightforge$engine().propagateChanges();
        tryScheduleUpdate();
    }

    /**
     * @author LightForge
     * @reason Queues work on the replacement engine.
     */
    @Overwrite
    public void propagateLightSources(ChunkPos pos) {
        lightforge$engine().propagateLightSources(pos);
        lightforge$engine().propagateChanges();
        tryScheduleUpdate();
    }

    /**
     * @author LightForge
     * @reason Queues work on the replacement engine.
     */
    @Overwrite
    public void setLightEnabled(ChunkPos pos, boolean lightEnabled) {
        lightforge$engine().setLightEnabled(pos, lightEnabled);
        lightforge$engine().propagateChanges();
        tryScheduleUpdate();
    }

    /**
     * @author LightForge
     * @reason Section data is stored on the chunk instead of vanilla storage.
     */
    @Overwrite
    public void queueSectionData(LightLayer lightType, SectionPos pos, @Nullable DataLayer nibbles) {
        ((ForgeLightLightingProvider) (Object) this).clientUpdateLight(lightType, pos, nibbles, false);
    }

    /**
     * @author LightForge
     * @reason Retention is handled by the replacement store.
     */
    @Overwrite
    public void retainData(ChunkPos pos, boolean retainData) {
        if (!retainData) {
            ((ForgeLightLightingProvider) (Object) this).clientRemoveLightData(pos);
        }
    }

    /**
     * @author LightForge
     * @reason Lighting runs on the replacement engine.
     */
    @Overwrite
    public CompletableFuture<ChunkAccess> initializeLight(ChunkAccess chunk, boolean lit) {
        if (lit && chunk.isLightCorrect()) {
            lightforge$engine().forceLoadInChunk(chunk, null);
            return CompletableFuture.completedFuture(chunk);
        }
        return lightChunk(chunk, lit);
    }

    /**
     * @author LightForge
     * @reason Lighting runs on the replacement engine.
     */
    @Overwrite
    public CompletableFuture<ChunkAccess> lightChunk(ChunkAccess chunk, boolean lit) {
        CompletableFuture<ChunkAccess> future = new CompletableFuture<>();
        lightforge$engine().scheduleChunkLight(chunk.getPos(), () -> {
            try {
                lightforge$engine().lightChunk(chunk, null);
                future.complete(chunk);
            } catch (Throwable ex) {
                LOGGER.error("Failed to light chunk {}", chunk.getPos(), ex);
                future.completeExceptionally(ex);
            }
        });
        lightforge$engine().propagateChanges();
        tryScheduleUpdate();
        return future;
    }

    @WrapOperation(method = "tryScheduleUpdate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/lighting/LevelLightEngine;hasLightWork()Z"))
    private boolean scheduleOnlyWhenDirty(ThreadedLevelLightEngine instance,
                                          Operation<Boolean> original) {
        return lightforge$engine().isQueueDirty() && original.call(instance);
    }
}
