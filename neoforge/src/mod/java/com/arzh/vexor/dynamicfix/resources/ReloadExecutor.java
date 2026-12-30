package com.arzh.vexor.dynamicfix.resources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import net.minecraft.ReportType;
import net.minecraft.ReportedException;
import net.minecraft.server.Bootstrap;

import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;

/** Builds the fork/join pool dedicated to resource reloading. */
public class ReloadExecutor {

    public static ExecutorService createCustomResourceReloadExecutor() {
        ClassLoader loader = ReloadExecutor.class.getClassLoader();
        AtomicInteger nextWorkerId = new AtomicInteger();
        ForkJoinPool.ForkJoinWorkerThreadFactory factory = pool -> {
            ForkJoinWorkerThread worker = new ForkJoinWorkerThread(pool) {
                @Override
                protected void onTermination(Throwable failure) {
                    if (failure != null) {
                        DynamicFix.LOGGER.warn("{} died", this.getName(), failure);
                    } else {
                        DynamicFix.LOGGER.debug("{} shutdown", this.getName());
                    }
                    super.onTermination(failure);
                }
            };
            // Pinning the classloader avoids lookup weirdness on some systems.
            worker.setContextClassLoader(loader);
            worker.setName("Worker-ResourceReload-" + nextWorkerId.getAndIncrement());
            return worker;
        };
        return new ForkJoinPool(ForkJoinPool.getCommonPoolParallelism(), factory,
                ReloadExecutor::handleWorkerFailure, true);
    }

    private static void handleWorkerFailure(Thread thread, Throwable failure) {
        Throwable cause = failure instanceof CompletionException ? failure.getCause() : failure;
        if (cause instanceof ReportedException reported) {
            Bootstrap.realStdoutPrintln(reported.getReport().getFriendlyReport(ReportType.CRASH));
            System.exit(-1);
        }
        DynamicFix.LOGGER.error(String.format("Caught exception in thread %s", thread), cause);
    }
}
