package com.arzh.vexor.workload;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Owns the shared {@link TaskScheduler} lifecycle.
 *
 * <p>Modules should submit through {@link #scheduler()} (or the runtime's
 * accessor) instead of creating their own thread pools. The instance form
 * exists for tests and for {@code VexorRuntime}, which owns one manager;
 * the static {@link #shared()} form is the process-wide fallback for code
 * that has no runtime reference yet.
 *
 * <p>Not to be confused with {@code taskflow.executor.ExecutorManager}:
 * that one is the chunk pipeline's ticket executor. This one is general
 * background work.
 */
public final class ExecutorManager implements AutoCloseable {

    private static final AtomicReference<ExecutorManager> SHARED = new AtomicReference<>();

    private final SchedulerConfig config;
    private final Consumer<String> logger;
    private volatile TaskScheduler scheduler;
    private volatile boolean shutDown;

    public ExecutorManager(SchedulerConfig config, Consumer<String> logger) {
        this.config = Objects.requireNonNull(config, "config");
        this.logger = logger != null ? logger : message -> { };
    }

    public ExecutorManager(SchedulerConfig config) {
        this(config, null);
    }

    /** The scheduler, created on first use. Throws after shutdown. */
    public TaskScheduler scheduler() {
        TaskScheduler current = scheduler;
        if (current != null) return current;
        synchronized (this) {
            if (shutDown) throw new IllegalStateException("ExecutorManager shut down");
            if (scheduler == null) scheduler = new TaskScheduler(config, logger);
            return scheduler;
        }
    }

    /** Metrics without forcing scheduler creation. */
    public SchedulerMetrics metrics() {
        TaskScheduler current = scheduler;
        if (current != null) return current.metrics();
        return new SchedulerMetrics(0, 0, 0, 0, 0, 0, 0, 0,
                config.workerCount(), config.queueCapacity(), true, shutDown, 0, 0, null);
    }

    public boolean isShutdown() { return shutDown; }

    /** Graceful: queued work drains. Idempotent. */
    public void shutdown() {
        TaskScheduler current;
        synchronized (this) {
            if (shutDown) return;
            shutDown = true;
            current = scheduler;
        }
        if (current != null) current.shutdown();
    }

    /** Immediate: queued work is cancelled, running work interrupted. */
    public void shutdownNow() {
        TaskScheduler current;
        synchronized (this) {
            shutDown = true;
            current = scheduler;
        }
        if (current != null) current.shutdownNow();
    }

    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        TaskScheduler current = scheduler;
        return current == null || current.awaitTermination(timeout, unit);
    }

    @Override
    public void close() {
        shutdownNow();
    }

    // ---- process-wide shared instance --------------------------------------

    /**
     * The shared manager, created with {@link SchedulerConfig#defaults()}
     * on first use. Prefer the runtime-owned instance where available.
     */
    public static ExecutorManager shared() {
        ExecutorManager current = SHARED.get();
        if (current != null && !current.isShutdown()) return current;
        ExecutorManager created = new ExecutorManager(SchedulerConfig.defaults());
        if (SHARED.compareAndSet(current, created)) return created;
        ExecutorManager winner = SHARED.get();
        created.shutdownNow();
        return winner;
    }

    /**
     * Installs a configured shared manager if none is live yet.
     *
     * @return true if this call installed it; false if one already existed
     *         (duplicate-init guard - the existing one wins)
     */
    public static boolean initShared(SchedulerConfig config, Consumer<String> logger) {
        ExecutorManager current = SHARED.get();
        if (current != null && !current.isShutdown()) return false;
        ExecutorManager created = new ExecutorManager(config, logger);
        if (SHARED.compareAndSet(current, created)) return true;
        created.shutdownNow();
        return false;
    }

    /** Shuts the shared manager down and clears it. Idempotent. */
    public static void shutdownShared() {
        ExecutorManager current = SHARED.getAndSet(null);
        if (current != null) current.shutdownNow();
    }
}
