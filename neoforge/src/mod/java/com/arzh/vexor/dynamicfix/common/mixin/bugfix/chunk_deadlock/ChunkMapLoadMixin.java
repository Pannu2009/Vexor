package com.arzh.vexor.dynamicfix.common.mixin.bugfix.chunk_deadlock;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Moves FULL-status promotion off the task sorter. Vanilla runs it inside the
 * sorter, so a blocking chunk load issued during promotion can deadlock the
 * sorter against itself; here promotion is queued through the sorter first
 * (preserving vanilla ordering) and then executed on the main-thread executor.
 */
@Mixin(ChunkStatusTasks.class)
public abstract class ChunkMapLoadMixin {
    @Unique
    private static final ThreadLocal<CompletableFuture<ChunkAccess>> DYNAMICFIX_PROMOTION =
            new ThreadLocal<>();

    @Redirect(method = "full", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;",
            ordinal = 0))
    private static CompletableFuture<ChunkAccess> dynamicfix$promoteOnMainThread(
            Supplier<ChunkAccess> promotion, Executor sorter,
            @Local(ordinal = 0, argsOnly = true) WorldGenContext context) {
        CompletableFuture<ChunkAccess> surrogate = new CompletableFuture<>();
        Executor mainThread = ((ServerChunkCacheAccessor) context.level().getChunkSource())
                .dynamicfix$getMainThreadProcessor();
        CompletableFuture.runAsync(() -> { }, sorter)
                .thenApplyAsync(ignored -> dynamicfix$runPromotion(promotion, surrogate), mainThread)
                .whenComplete((chunk, failure) -> dynamicfix$settle(surrogate, chunk, failure));
        return surrogate;
    }

    @Unique
    private static ChunkAccess dynamicfix$runPromotion(Supplier<ChunkAccess> promotion,
                                                       CompletableFuture<ChunkAccess> surrogate) {
        DYNAMICFIX_PROMOTION.set(surrogate);
        try {
            return promotion.get();
        } finally {
            DYNAMICFIX_PROMOTION.remove();
        }
    }

    @Unique
    private static void dynamicfix$settle(CompletableFuture<ChunkAccess> surrogate,
                                          ChunkAccess chunk, Throwable failure) {
        if (failure == null) {
            surrogate.complete(chunk);
        } else if (!surrogate.isDone()) {
            surrogate.completeExceptionally(failure);
        } else {
            // The chunk already went visible at FULL, so surface the failure as
            // a fatal server error instead of completing a finished future.
            CrashReport report = CrashReport.forThrowable(failure,
                    "Exception during promotion of chunk to FULL status");
            MinecraftServer.setFatalException(new ReportedException(report));
        }
    }

    @Inject(method = "lambda$full$2", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;runPostLoad()V"))
    private static void dynamicfix$publishPromotedChunk(CallbackInfoReturnable<ChunkAccess> callback,
                                                        @Local(ordinal = 0) LevelChunk chunk) {
        CompletableFuture<ChunkAccess> surrogate = DYNAMICFIX_PROMOTION.get();
        if (surrogate != null) {
            surrogate.complete(chunk);
        }
    }
}
