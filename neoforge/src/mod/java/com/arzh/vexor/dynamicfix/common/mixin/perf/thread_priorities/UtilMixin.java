package com.arzh.vexor.dynamicfix.common.mixin.perf.thread_priorities;

import net.minecraft.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;

/** Runs background pool workers below normal priority so the game thread wins. */
@Mixin(Util.class)
public class UtilMixin {
    @ModifyArg(method = "makeExecutor",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/concurrent/ForkJoinPool;<init>(ILjava/util/concurrent/ForkJoinPool$ForkJoinWorkerThreadFactory;Ljava/lang/Thread$UncaughtExceptionHandler;Z)V"),
            index = 1)
    private static ForkJoinPool.ForkJoinWorkerThreadFactory dynamicfix$deprioritiseWorkers(
            ForkJoinPool.ForkJoinWorkerThreadFactory delegate) {
        return pool -> {
            ForkJoinWorkerThread worker = delegate.newThread(pool);
            // Fixed rather than configurable: reading config here caused classloading trouble.
            worker.setPriority(4);
            return worker;
        };
    }
}
