package com.arzh.vexor.dynamicfix.common.mixin.perf.release_protochunks;

import com.arzh.vexor.dynamicfix.duck.release_protochunks.IClearableChunkHolder;
import com.arzh.vexor.dynamicfix.duck.release_protochunks.ISuspendedHolderTrackingChunkMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/**
 * Releases proto-chunk holders that have sat idle past the grace period,
 * bounded per tick so unloading never monopolises the server thread.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin implements ISuspendedHolderTrackingChunkMap {
    @Unique
    private static final int dynamicfix$IDLE_TICKS_BEFORE_SUSPEND = 100;

    @Unique
    private static final int dynamicfix$MAX_SUSPENDS_PER_TICK = 50;

    @Unique
    private static final int dynamicfix$MAX_SCANS_PER_TICK = 500;

    @Unique
    private static final int dynamicfix$BACKLOG_FORCE_THRESHOLD = 1000;

    @Shadow
    @Final
    public Long2ObjectLinkedOpenHashMap<ChunkHolder> updatingChunkMap;

    @Shadow
    @Final
    private BlockableEventLoop<Runnable> mainThreadExecutor;

    @Shadow
    protected abstract void lambda$scheduleUnload$12(ChunkHolder holder, long chunkPos);

    @Shadow
    @Final
    public Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    @Unique
    private final Long2IntOpenHashMap dynamicfix$suspendCandidates = new Long2IntOpenHashMap();

    @Unique
    private int dynamicfix$tickCounter = 0;

    @Inject(method = "processUnloads(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
    private void dynamicfix$suspendIdleProtoChunks(BooleanSupplier hasMoreTime, CallbackInfo ci) {
        int tick = ++this.dynamicfix$tickCounter;
        int suspended = 0;
        int scanned = 0;
        var cursor = this.dynamicfix$suspendCandidates.long2IntEntrySet().fastIterator();
        while (cursor.hasNext()
                && suspended < dynamicfix$MAX_SUSPENDS_PER_TICK
                && scanned < dynamicfix$MAX_SCANS_PER_TICK
                && (hasMoreTime.getAsBoolean()
                        || this.dynamicfix$suspendCandidates.size() > dynamicfix$BACKLOG_FORCE_THRESHOLD)) {
            scanned++;
            var entry = cursor.next();
            long packedPos = entry.getLongKey();
            ChunkHolder holder = this.updatingChunkMap.get(packedPos);

            boolean goneOrPromoted = holder == null
                    || holder.getTicketLevel() < IClearableChunkHolder.LOWEST_DROPPABLE_TICKET_LEVEL
                    || !ChunkLevel.isLoaded(holder.getTicketLevel());
            if (goneOrPromoted) {
                cursor.remove();
                continue;
            }
            if (!holder.isReadyForSaving()) {
                // Generation/save dependencies still hold it; restart its idle clock.
                entry.setValue(tick);
                continue;
            }
            if (tick - entry.getIntValue() < dynamicfix$IDLE_TICKS_BEFORE_SUSPEND) {
                continue;
            }

            cursor.remove();
            // Run the unload bookkeeping inline rather than queueing it; once
            // this returns the holder's data is safe to release.
            this.pendingUnloads.put(packedPos, holder);
            this.lambda$scheduleUnload$12(holder, packedPos);
            ((IClearableChunkHolder) holder).dynamicfix$resetProtoChunkFutures();
            suspended++;
        }
    }

    @Override
    public void dynamicfix$markForSuspensionCheck(ChunkPos pos) {
        this.dynamicfix$suspendCandidates.put(pos.toLong(), this.dynamicfix$tickCounter);
    }

    @Override
    public Executor dynamicfix$getMainThreadExecutor() {
        return this.mainThreadExecutor;
    }
}
