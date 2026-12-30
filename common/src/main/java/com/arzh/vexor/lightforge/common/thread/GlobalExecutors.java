package com.arzh.vexor.lightforge.common.thread;

import com.arzh.vexor.lightforge.common.config.Config;
import com.arzh.vexor.taskflow.executor.ExecutorManager;

import java.util.concurrent.atomic.AtomicInteger;

public final class GlobalExecutors {

    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(0);

    public static final ExecutorManager prioritizedScheduler =
            new ExecutorManager(Config.PARALLELISM, thread ->
                    thread.setName("vexor-light-%d".formatted(THREAD_COUNTER.getAndIncrement())));

    private static final boolean FORCE_ENABLED = Boolean.getBoolean("lightforge.force_enabled");

    public static final boolean ENABLED =
            SchedulingUtil.isExternallyManaged() || FORCE_ENABLED || Config.PARALLELISM > 1;

    static {
        if (SchedulingUtil.isExternallyManaged()) {
            System.out.println("[vexor] Lighting scaling is enabled in externally managed mode");
        } else if (FORCE_ENABLED) {
            System.out.println("[vexor] Lighting scaling is forced enabled, using %d threads"
                    .formatted(Config.PARALLELISM));
        } else if (ENABLED) {
            System.out.println("[vexor] Lighting scaling is enabled, using %d threads"
                    .formatted(Config.PARALLELISM));
        } else {
            System.out.println("[vexor] Lighting scaling is disabled (due to low parallelism in the settings)");
        }
    }

    private GlobalExecutors() {
    }
}
