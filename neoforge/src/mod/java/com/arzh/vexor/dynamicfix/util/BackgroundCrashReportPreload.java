package com.arzh.vexor.dynamicfix.util;

import net.minecraft.CrashReport;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** Warms up crash-report classes on a daemon thread so a later crash is fast. */
public final class BackgroundCrashReportPreload {
    private static FutureTask<Void> pending;

    private BackgroundCrashReportPreload() {
    }

    public static void start() {
        FutureTask<Void> preload = new FutureTask<>(CrashReport::preload, null);
        pending = preload;
        Thread worker = new Thread(preload, "vexor crash report preload");
        worker.setDaemon(true);
        worker.start();
    }

    public static void join() {
        FutureTask<Void> preload = pending;
        pending = null;
        if (preload == null) {
            return;
        }
        try {
            preload.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failed) {
            throw propagate(failed.getCause());
        }
    }

    private static RuntimeException propagate(Throwable cause) {
        if (cause instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        return new RuntimeException(cause);
    }
}
