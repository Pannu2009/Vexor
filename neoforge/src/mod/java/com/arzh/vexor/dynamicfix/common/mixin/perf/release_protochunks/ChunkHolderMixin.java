package com.arzh.vexor.dynamicfix.common.mixin.perf.release_protochunks;

import com.arzh.vexor.dynamicfix.duck.release_protochunks.IClearableChunkHolder;
import com.arzh.vexor.dynamicfix.duck.release_protochunks.ISuspendedHolderTrackingChunkMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Lets a demoted holder drop its proto-chunk: futures can be reset on demand,
 * and holders that fall to a droppable ticket level register themselves for
 * a suspension check once their save chain settles.
 */
@Mixin(ChunkHolder.class)
public abstract class ChunkHolderMixin extends GenerationChunkHolder implements IClearableChunkHolder {

    @Shadow
    private CompletableFuture<ChunkAccess> saveSync;

    @Shadow
    private int ticketLevel;

    @Shadow
    @Final
    private ChunkHolder.PlayerProvider playerProvider;

    public ChunkHolderMixin(ChunkPos pos) {
        super(pos);
    }

    @Override
    public void dynamicfix$resetProtoChunkFutures() {
        for (int slot = 0; slot < this.futures.length(); slot++) {
            this.futures.set(slot, null);
        }
        this.saveSync = CompletableFuture.completedFuture(null);
        this.startedWork.set(null);
    }

    @Inject(method = "addSaveDependency", at = @At("RETURN"))
    private void dynamicfix$recheckAfterSaveDependency(CompletableFuture<?> future, CallbackInfo ci) {
        dynamicfix$queueSuspensionCheck();
    }

    @Inject(method = "updateFutures", at = @At("RETURN"))
    private void dynamicfix$recheckAfterFutureUpdate(ChunkMap chunkMap, Executor executor, CallbackInfo ci) {
        dynamicfix$queueSuspensionCheck();
    }

    @Unique
    private void dynamicfix$queueSuspensionCheck() {
        boolean droppable = this.ticketLevel >= LOWEST_DROPPABLE_TICKET_LEVEL
                && ChunkLevel.isLoaded(this.ticketLevel);
        if (!droppable) {
            return;
        }
        ISuspendedHolderTrackingChunkMap tracker = (ISuspendedHolderTrackingChunkMap) this.playerProvider;
        this.saveSync.whenCompleteAsync((result, failure) -> {
            if (this.getLatestChunk() != null) {
                tracker.dynamicfix$markForSuspensionCheck(this.pos);
            }
        }, tracker.dynamicfix$getMainThreadExecutor());
    }
}
