package com.arzh.vexor.dynamicfix.common.mixin.feature.cause_lag_by_disabling_threads;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Diagnostic feature: section meshing runs on a small shared pool instead of
 * the executor handed to the dispatcher, so thread-starvation lag can be
 * reproduced on demand. Pool ceiling is a quarter of the cores, clamped to
 * [1, 10], with one core thread kept alive and an unbounded backlog.
 */
@Mixin(SectionRenderDispatcher.class)
@ClientOnlyMixin
public class ChunkRenderDispatcherMixin {
    private static final Executor VEXOR$SECTION_POOL = buildPool();

    private static Executor buildPool() {
        int ceiling = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 10);
        return new ThreadPoolExecutor(1, ceiling, 0L, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
    }

    @ModifyVariable(method = "<init>*", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static Executor vexor$swapInSectionPool(Executor supplied) {
        return VEXOR$SECTION_POOL;
    }
}
