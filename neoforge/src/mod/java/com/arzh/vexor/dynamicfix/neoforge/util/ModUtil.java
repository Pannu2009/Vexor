package com.arzh.vexor.dynamicfix.neoforge.util;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;

/**
 * A common pool whose workers inherit the class loader that was current when
 * this class loaded, so mod classes resolve the same way they do on the
 * loading thread.
 */
public class ModUtil {
    private static final Set<Class<?>> erroredContexts = new HashSet<>();

    private static final ClassLoader LOADING_CLASS_LOADER =
            Thread.currentThread().getContextClassLoader();

    private static class DynamicFixForkJoinWorkerThread extends ForkJoinWorkerThread {
        DynamicFixForkJoinWorkerThread(ForkJoinPool pool) {
            super(pool);
            setContextClassLoader(LOADING_CLASS_LOADER);
        }
    }

    public static ForkJoinPool commonPool = new ForkJoinPool(
            ForkJoinPool.getCommonPoolParallelism(),
            DynamicFixForkJoinWorkerThread::new,
            null,
            false);
}
