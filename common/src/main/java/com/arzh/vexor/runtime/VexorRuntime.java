package com.arzh.vexor.runtime;

import com.arzh.vexor.workload.ExecutorManager;
import com.arzh.vexor.workload.SchedulerConfig;
import com.arzh.vexor.workload.TaskScheduler;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Module registry + lifecycle for Vexor.
 *
 * <p>Replaces the hand-ordered init list in the mod constructor with:
 * <ul>
 *   <li><b>Registry</b> - modules register by unique id, optionally with
 *       dependencies; init order is a stable topological sort (registration
 *       order breaks ties, so existing order is preserved when no
 *       dependencies are declared).</li>
 *   <li><b>Duplicate-init guard</b> - {@link #start()} runs at most once;
 *       a second call is a logged no-op returning {@code false}. Duplicate
 *       module ids are rejected at registration.</li>
 *   <li><b>Partial-failure isolation</b> - a module whose init throws is
 *       {@link ModuleState#FAILED}, its dependents {@link ModuleState#SKIPPED},
 *       and every unrelated module still starts. {@code start()} itself
 *       does not throw for module failures; inspect {@link #modules()} /
 *       {@link #failures()}.</li>
 *   <li><b>Shutdown</b> - reverse init order, each module isolated, then
 *       the shared scheduler stops. Idempotent.</li>
 *   <li><b>Shared workload</b> - owns one {@link ExecutorManager} /
 *       {@link TaskScheduler} for all modules (see {@link #scheduler()}).</li>
 * </ul>
 *
 * <p>One-shot: after {@link #shutdown()} a runtime cannot restart; make a
 * new instance (tests do). Pure Java, no Minecraft types.
 */
public final class VexorRuntime {

    public enum RuntimeState { NEW, STARTING, RUNNING, STOPPING, STOPPED }

    /** Init/shutdown callbacks for adapting existing static init methods. */
    @FunctionalInterface
    public interface ModuleAction {
        void run() throws Throwable;
    }

    private static final AtomicReference<VexorRuntime> SHARED = new AtomicReference<>();

    private final RuntimeLogger logger;
    private final ExecutorManager executors;
    private final Map<String, Entry> registry = new LinkedHashMap<>();
    private final List<Entry> initOrder = new ArrayList<>();
    private RuntimeState state = RuntimeState.NEW;

    private static final class Entry {
        final VexorModule module;
        ModuleState state = ModuleState.REGISTERED;
        long initMillis = -1;
        String detail = "";
        Throwable failure;

        Entry(VexorModule module) { this.module = module; }

        ModuleInfo info() {
            return new ModuleInfo(module.id(), state, module.dependencies(),
                    initMillis, detail, failure);
        }
    }

    public VexorRuntime(RuntimeLogger logger, SchedulerConfig schedulerConfig) {
        this.logger = logger != null ? logger : RuntimeLogger.NOOP;
        this.executors = new ExecutorManager(
                schedulerConfig != null ? schedulerConfig : SchedulerConfig.defaults(),
                message -> this.logger.warn("VexorRuntime", message));
    }

    public VexorRuntime(RuntimeLogger logger) {
        this(logger, null);
    }

    public VexorRuntime() {
        this(null, null);
    }

    // ---- registry ----------------------------------------------------------

    /**
     * Registers a module. Only valid before {@link #start()}.
     *
     * @throws IllegalArgumentException on a duplicate or blank id
     * @throws IllegalStateException    if the runtime already started
     */
    public synchronized VexorRuntime register(VexorModule module) {
        Objects.requireNonNull(module, "module");
        String id = module.id();
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("module id is blank");
        }
        if (state != RuntimeState.NEW) {
            throw new IllegalStateException(
                    "cannot register " + id + ": runtime already " + state);
        }
        if (registry.putIfAbsent(id, new Entry(module)) != null) {
            throw new IllegalArgumentException("duplicate module id: " + id);
        }
        return this;
    }

    /** Adapts an existing static init (and optional shutdown) as a module. */
    public VexorRuntime register(String id, Set<String> dependencies,
                                 ModuleAction init, ModuleAction shutdown) {
        Objects.requireNonNull(init, "init");
        Set<String> deps = dependencies != null ? Set.copyOf(dependencies) : Set.of();
        return register(new VexorModule() {
            @Override public String id() { return id; }
            @Override public Set<String> dependencies() { return deps; }
            @Override public void init(ModuleContext context) throws Throwable { init.run(); }
            @Override public void shutdown() throws Throwable {
                if (shutdown != null) shutdown.run();
            }
        });
    }

    public VexorRuntime register(String id, ModuleAction init) {
        return register(id, Set.of(), init, null);
    }

    public VexorRuntime register(String id, ModuleAction init, ModuleAction shutdown) {
        return register(id, Set.of(), init, shutdown);
    }

    // ---- lifecycle -----------------------------------------------------------

    /**
     * Initialises every registered module in dependency order.
     *
     * @return true if this call performed the start; false if the runtime
     *         had already started/stopped (duplicate-init guard)
     */
    public synchronized boolean start() {
        if (state != RuntimeState.NEW) {
            logger.warn("VexorRuntime", "start() ignored: runtime already " + state);
            return false;
        }
        state = RuntimeState.STARTING;
        List<Entry> order = topologicalOrder();
        for (Entry entry : order) {
            String blockedBy = firstUnmetDependency(entry);
            if (blockedBy != null) {
                entry.state = ModuleState.SKIPPED;
                entry.detail = blockedBy;
                logger.warn("VexorRuntime", "Module " + entry.module.id()
                        + " skipped: " + blockedBy);
                continue;
            }
            entry.state = ModuleState.INITIALIZING;
            long started = System.nanoTime();
            try {
                entry.module.init(new ModuleContext(
                        entry.module.id(), this, executors.scheduler(), logger));
                entry.initMillis = (System.nanoTime() - started) / 1_000_000L;
                entry.state = ModuleState.ACTIVE;
                initOrder.add(entry);
            } catch (Throwable t) {
                // Isolation: record and keep starting unrelated modules.
                entry.initMillis = (System.nanoTime() - started) / 1_000_000L;
                entry.state = ModuleState.FAILED;
                entry.failure = t;
                entry.detail = String.valueOf(t);
                logger.error("VexorRuntime", "Module " + entry.module.id()
                        + " FAILED to initialise (isolated, continuing): " + t);
            }
        }
        state = RuntimeState.RUNNING;
        long active = registry.values().stream()
                .filter(e -> e.state == ModuleState.ACTIVE).count();
        logger.info("VexorRuntime", "Runtime started: " + active + "/"
                + registry.size() + " modules active");
        return true;
    }

    /**
     * Shuts ACTIVE modules down in reverse init order (each isolated),
     * then stops the shared scheduler. Idempotent; safe before start.
     */
    public synchronized void shutdown() {
        if (state == RuntimeState.STOPPED || state == RuntimeState.STOPPING) return;
        boolean wasRunning = state == RuntimeState.RUNNING || state == RuntimeState.STARTING;
        state = RuntimeState.STOPPING;
        if (wasRunning) {
            for (int i = initOrder.size() - 1; i >= 0; i--) {
                Entry entry = initOrder.get(i);
                entry.state = ModuleState.STOPPING;
                try {
                    entry.module.shutdown();
                    entry.state = ModuleState.STOPPED;
                } catch (Throwable t) {
                    entry.state = ModuleState.STOPPED;
                    entry.detail = "shutdown failed: " + t;
                    logger.error("VexorRuntime", "Module " + entry.module.id()
                            + " shutdown failed (isolated, continuing): " + t);
                }
            }
        }
        executors.shutdownNow();
        state = RuntimeState.STOPPED;
        logger.info("VexorRuntime", "Runtime stopped");
    }

    // ---- queries -------------------------------------------------------------

    public synchronized RuntimeState state() { return state; }

    public synchronized boolean isRunning() { return state == RuntimeState.RUNNING; }

    public synchronized boolean isActive(String moduleId) {
        Entry entry = registry.get(moduleId);
        return entry != null && entry.state == ModuleState.ACTIVE;
    }

    /** Snapshot of every registered module, in registration order. */
    public synchronized List<ModuleInfo> modules() {
        List<ModuleInfo> result = new ArrayList<>(registry.size());
        for (Entry entry : registry.values()) result.add(entry.info());
        return List.copyOf(result);
    }

    public synchronized ModuleInfo module(String moduleId) {
        Entry entry = registry.get(moduleId);
        return entry != null ? entry.info() : null;
    }

    /** Modules that FAILED or were SKIPPED during start. */
    public synchronized List<ModuleInfo> failures() {
        List<ModuleInfo> result = new ArrayList<>();
        for (Entry entry : registry.values()) {
            if (entry.state == ModuleState.FAILED || entry.state == ModuleState.SKIPPED) {
                result.add(entry.info());
            }
        }
        return List.copyOf(result);
    }

    /** The shared bounded scheduler for background work. */
    public TaskScheduler scheduler() {
        return executors.scheduler();
    }

    public ExecutorManager executors() {
        return executors;
    }

    // ---- ordering --------------------------------------------------------------

    /**
     * Stable Kahn topological sort: among modules whose dependencies are
     * all placed, registration order wins. Modules left over (dependency
     * cycle, or depending on a cycle) are appended in registration order
     * and will be SKIPPED by the dependency check, since a cycle member
     * can never be ACTIVE first.
     */
    private List<Entry> topologicalOrder() {
        Map<String, Integer> pendingDeps = new LinkedHashMap<>();
        for (Entry entry : registry.values()) {
            int count = 0;
            for (String dep : entry.module.dependencies()) {
                if (registry.containsKey(dep)) count++;
            }
            pendingDeps.put(entry.module.id(), count);
        }
        Deque<Entry> ready = new ArrayDeque<>();
        for (Entry entry : registry.values()) {
            if (pendingDeps.get(entry.module.id()) == 0) ready.addLast(entry);
        }
        List<Entry> order = new ArrayList<>(registry.size());
        while (!ready.isEmpty()) {
            Entry entry = ready.pollFirst();
            order.add(entry);
            for (Entry candidate : registry.values()) {
                if (candidate.module.dependencies().contains(entry.module.id())
                        && pendingDeps.merge(candidate.module.id(), -1, Integer::sum) == 0) {
                    ready.addLast(candidate);
                }
            }
        }
        if (order.size() < registry.size()) {
            for (Entry entry : registry.values()) {
                if (!order.contains(entry)) {
                    logger.warn("VexorRuntime", "Module " + entry.module.id()
                            + " is in or behind a dependency cycle");
                    order.add(entry);
                }
            }
        }
        return order;
    }

    /** Null if every dependency is ACTIVE, else a human-readable reason. */
    private String firstUnmetDependency(Entry entry) {
        for (String dep : entry.module.dependencies()) {
            Entry dependency = registry.get(dep);
            if (dependency == null) return "missing dependency " + dep;
            if (dependency.state != ModuleState.ACTIVE) {
                return "dependency " + dep + " is " + dependency.state;
            }
        }
        return null;
    }

    // ---- process-wide shared instance -------------------------------------------

    /**
     * The shared runtime, created on first use with the given logger
     * (later calls ignore the logger). The mod constructor uses this so a
     * duplicate construction hits the duplicate-init guard instead of
     * re-initialising every module.
     */
    public static VexorRuntime shared(RuntimeLogger logger) {
        VexorRuntime current = SHARED.get();
        if (current != null) return current;
        VexorRuntime created = new VexorRuntime(logger);
        return SHARED.compareAndSet(null, created) ? created : SHARED.get();
    }

    public static VexorRuntime shared() {
        return shared(null);
    }

    /** Test/restart hook: clears the shared instance, shutting it down. */
    public static void shutdownShared() {
        VexorRuntime current = SHARED.getAndSet(null);
        if (current != null) current.shutdown();
    }
}
