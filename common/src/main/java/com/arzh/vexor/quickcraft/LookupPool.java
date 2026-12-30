package com.arzh.vexor.quickcraft;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.ReportType;
import net.minecraft.ReportedException;
import net.minecraft.server.Bootstrap;

/**
 * The small worker pool recipe matching runs on. At most two threads, so a
 * weak machine is never swamped by lookups.
 */
public final class LookupPool {

    private static final Logger LOGGER = LogManager.getLogger(LookupPool.class);
    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger();
    private static ForkJoinPool pool;

    private LookupPool() {
    }

    public static void start(Object context) {
        ClassLoader loader = context.getClass().getClassLoader();
        int parallelism = Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 2);
        pool = new ForkJoinPool(parallelism, forkJoinPool -> {
            ForkJoinWorkerThread thread = new ForkJoinWorkerThread(forkJoinPool) {
            };
            thread.setContextClassLoader(loader);
            thread.setName("vexor Recipe Lookup Thread: " + THREAD_COUNTER.incrementAndGet());
            return thread;
        }, LookupPool::reportThreadFailure, true);
    }

    private static void reportThreadFailure(Thread thread, Throwable cause) {
        Throwable unwrapped = cause instanceof CompletionException && cause.getCause() != null
            ? cause.getCause()
            : cause;
        if (unwrapped instanceof ReportedException reported) {
            Bootstrap.realStdoutPrintln(reported.getReport().getFriendlyReport(ReportType.CRASH));
            System.exit(-1);
        }
        LOGGER.error("Caught exception in thread " + thread, unwrapped);
    }

    private static ForkJoinPool requirePool() {
        if (pool == null) {
            throw new IllegalStateException("Tried to run a task in parallel before vexor has been initialized!");
        }
        return pool;
    }

    public static void run(Runnable task) {
        requirePool().invoke(ForkJoinTask.adapt(task));
    }

    public static <T> T call(Callable<T> task) {
        return requirePool().invoke(ForkJoinTask.adapt(task));
    }

    /**
     * Runs {@code task} on the pool, giving up after {@code limit}. On
     * timeout the caller gets {@code fallback} instead of a result.
     */
    public static <T> T callWithDeadline(Callable<T> task, long limit, TimeUnit unit, T fallback,
                                         Supplier<String> timeoutMessage) {
        ForkJoinTask<T> submitted = requirePool().submit(ForkJoinTask.adapt(task));
        try {
            return submitted.get(limit, unit);
        } catch (InterruptedException | TimeoutException e) {
            QuickCraft.LOGGER.error(timeoutMessage.get());
            e.printStackTrace();
            dumpLookupThreads();
            return fallback;
        } catch (ExecutionException e) {
            QuickCraft.LOGGER.error("Exception during multithreaded recipe lookup");
            e.printStackTrace();
            throw new RuntimeException(e.getCause());
        }
    }

    public static void dumpLookupThreads() {
        ThreadInfo[] infos = ManagementFactory.getThreadMXBean().dumpAllThreads(true, true);
        QuickCraft.LOGGER.debug(Arrays.stream(infos)
            .filter(info -> info.getThreadName().startsWith("vexor"))
            .map(Object::toString)
            .collect(Collectors.joining()));
    }
}
