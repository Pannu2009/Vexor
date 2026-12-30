package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.BackgroundGate;
import com.arzh.vexor.chroniccore.ChronicLog;
import com.arzh.vexor.chroniccore.DistanceCap;
import com.arzh.vexor.chroniccore.MaintenanceTask;
import com.arzh.vexor.chroniccore.MemoryTrimmer;
import com.arzh.vexor.chroniccore.MeshingGate;
import com.arzh.vexor.chroniccore.PressureState;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Applies {@link BehaviorPolicy.Decision}s to the owning modules —
 * the live half of ChronicBrain. Two layers:
 *
 * <ul>
 *   <li>State layer ({@link #applyState}): meshing pause/worker cap
 *       and distance caps per pressure state, re-asserted on every
 *       transition so stepping down lifts exactly one layer.</li>
 *   <li>Decision lanes ({@link #applyDecision}): RAM cache trim,
 *       CPU background defer, extra-render budget, chunk-queue
 *       order, idle maintenance. Applied every tick but dispatched
 *       only on change, so a steady decision costs nothing.</li>
 * </ul>
 *
 * <p>Recovery restore is gradual: budgets tighten immediately but
 * loosen by at most {@link BehaviorPolicy#MAX_RESTORE_STEP_FRACTION}
 * per restore interval (the state dwell), so a borderline machine
 * does not thrash its lanes between full and cut. Cache keep-fraction
 * loosening only raises the ceiling — caches regrow by use, nothing
 * is forced back in.
 *
 * <p>Safety: every module call is isolated (a throwing module is
 * logged and skipped), everything is reversible, no
 * {@code System.gc()}, no chunk unload, no gameplay-state mutation.
 * Calls arrive on the sampler thread; module interfaces require
 * non-blocking hand-offs, so no Minecraft state is touched off-thread.
 *
 * <p>Dead-memory hygiene: lane lists hold strong references (builder
 * lanes such as anonymous trimmers/gates may be owned by nothing
 * else, so weakening them would silently drop live lanes). Instead
 * registration is de-duplicated by identity and capped per lane kind,
 * so re-wiring the same lane on every level load — or a buggy host
 * registering fresh lanes forever — cannot grow retention without
 * bound, and every lane kind has a remove path so a level-scoped lane
 * can detach on unload instead of pinning its level through the
 * brain. Removing a lane while budgets are cut restores that lane
 * first (guarded), so it is never left capped after detaching.
 */
final class ActionLadder {

    static final String MODULE = "ChronicBrain";
    /** Hard bound per lane kind; real wiring uses a handful. */
    static final int MAX_LANES_PER_KIND = 64;
    private static final double EPSILON = 1e-9;

    private final List<MemoryTrimmer> trimmers = new CopyOnWriteArrayList<>();
    private final List<MeshingGate> meshingGates = new CopyOnWriteArrayList<>();
    private final List<DistanceCap> distanceCaps = new CopyOnWriteArrayList<>();
    private final List<BackgroundGate> backgroundGates = new CopyOnWriteArrayList<>();
    private final List<MaintenanceTask> maintenanceTasks = new CopyOnWriteArrayList<>();
    private final ChronicLog log;
    private final long restoreIntervalMs;
    /** Serialises lane-list mutation; iteration stays lock-free over
     *  the copy-on-write snapshots. */
    private final Object laneLock = new Object();

    // Currently dispatched lane values. 1.0 = untouched budget.
    private double appliedBackground = 1.0;
    private double appliedCacheKeep = 1.0;
    private double appliedExtraRender = 1.0;
    private boolean appliedClearSoft;
    private MeshingGate.ChunkOrder appliedChunkOrder = MeshingGate.ChunkOrder.FIFO;
    private int appliedChunkRadius = MeshingGate.NO_RADIUS_LIMIT;
    private long lastRestoreMs = Long.MIN_VALUE;
    private long lastMaintenanceMs = Long.MIN_VALUE;

    ActionLadder(List<MemoryTrimmer> trimmers, List<MeshingGate> meshingGates,
                 List<DistanceCap> distanceCaps,
                 List<BackgroundGate> backgroundGates,
                 List<MaintenanceTask> maintenanceTasks,
                 long restoreIntervalMs, ChronicLog log) {
        this.restoreIntervalMs = Math.max(0L, restoreIntervalMs);
        this.log = log;
        addInitial(this.trimmers, trimmers, "trimmer");
        addInitial(this.meshingGates, meshingGates, "meshingGate");
        addInitial(this.distanceCaps, distanceCaps, "distanceCap");
        addInitial(this.backgroundGates, backgroundGates, "backgroundGate");
        addInitial(this.maintenanceTasks, maintenanceTasks, "maintenanceTask");
    }

    /** Builder lanes: same identity dedupe and cap as live lanes, but
     *  no dispatched-marker reset (nothing dispatched yet). */
    private <T> void addInitial(List<T> lanes, List<T> initial, String kind) {
        if (initial == null) {
            return;
        }
        for (T lane : initial) {
            addUnique(lanes, lane, kind);
        }
    }

    /**
     * Add {@code lane} unless the identical instance is already
     * registered. Returns true when the lane is registered after the
     * call (added now or already present), false for null or when the
     * per-kind cap refuses it (existing lanes keep working).
     */
    private <T> boolean addUnique(List<T> lanes, T lane, String kind) {
        if (lane == null) {
            return false;
        }
        synchronized (laneLock) {
            for (T current : lanes) {
                if (current == lane) {
                    return true;
                }
            }
            if (lanes.size() >= MAX_LANES_PER_KIND) {
                try {
                    log.warn(MODULE, "lane cap reached, refusing new "
                            + kind + " (cap=" + MAX_LANES_PER_KIND
                            + "); existing lanes unaffected");
                } catch (Throwable ignored) {
                }
                return false;
            }
            lanes.add(lane);
            return true;
        }
    }

    /** Identity removal; true when the lane was registered. */
    private <T> boolean removeIdentity(List<T> lanes, T lane) {
        if (lane == null) {
            return false;
        }
        synchronized (laneLock) {
            boolean present = false;
            for (T current : lanes) {
                if (current == lane) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                return false;
            }
            // Rebuild without the lane instead of remove(Object), whose
            // equals() semantics could drop a different, equal lane.
            List<T> kept = new java.util.ArrayList<>(lanes.size() - 1);
            for (T current : lanes) {
                if (current != lane) {
                    kept.add(current);
                }
            }
            lanes.clear();
            lanes.addAll(kept);
            return true;
        }
    }

    // Live registration: host lanes (ChronicX meshing, distance caps)
    // may attach after the brain starts. CopyOnWrite lists make this
    // safe from any thread; a late lane picks up the current decision
    // on the next tick because dispatch is change-based per lane value
    // and registration resets the dispatched marker for its lane.
    boolean addTrimmer(MemoryTrimmer trimmer) {
        boolean registered = addUnique(trimmers, trimmer, "trimmer");
        if (registered) {
            appliedCacheKeep = Double.NaN; // force re-dispatch
            appliedClearSoft = false;
        }
        return registered;
    }

    boolean addMeshingGate(MeshingGate gate) {
        boolean registered = addUnique(meshingGates, gate, "meshingGate");
        if (registered) {
            appliedChunkOrder = null; // force re-dispatch
        }
        return registered;
    }

    boolean addDistanceCap(DistanceCap cap) {
        boolean registered = addUnique(distanceCaps, cap, "distanceCap");
        if (registered) {
            appliedExtraRender = Double.NaN;
        }
        return registered;
    }

    boolean addBackgroundGate(BackgroundGate gate) {
        boolean registered = addUnique(backgroundGates, gate, "backgroundGate");
        if (registered) {
            appliedBackground = Double.NaN;
        }
        return registered;
    }

    boolean addMaintenanceTask(MaintenanceTask task) {
        return addUnique(maintenanceTasks, task, "maintenanceTask");
    }

    // Removal (level unload / host teardown): detach the lane so the
    // brain stops retaining it, restoring its budget first when the
    // brain is actively dispatching (restore=false in observe-only,
    // where nothing was ever cut). Markers reset so remaining lanes
    // re-receive the current decision on the next tick even if a tick
    // raced the removal. Returns true when the lane was registered.

    boolean removeTrimmer(MemoryTrimmer trimmer, boolean restore) {
        appliedCacheKeep = Double.NaN;
        boolean removed = removeIdentity(trimmers, trimmer);
        if (removed) {
            appliedCacheKeep = Double.NaN;
            appliedClearSoft = false;
            if (restore) {
                guard("trimmer-remove-restore",
                        () -> trimmer.trimToFraction(1.0));
            }
        }
        return removed;
    }

    boolean removeMeshingGate(MeshingGate gate, boolean restore) {
        appliedChunkOrder = null;
        boolean removed = removeIdentity(meshingGates, gate);
        if (removed) {
            appliedChunkOrder = null;
            if (restore) {
                guard("meshing-remove-restore", () -> {
                    gate.setPausedExceptVisible(false);
                    gate.setPaused(false);
                    gate.setWorkerCap(MeshingGate.UNCAPPED);
                    gate.setChunkOrder(MeshingGate.ChunkOrder.FIFO,
                            MeshingGate.NO_RADIUS_LIMIT);
                });
            }
        }
        return removed;
    }

    boolean removeDistanceCap(DistanceCap cap, boolean restore) {
        appliedExtraRender = Double.NaN;
        boolean removed = removeIdentity(distanceCaps, cap);
        if (removed) {
            appliedExtraRender = Double.NaN;
            if (restore) {
                guard("distance-remove-restore", () -> {
                    cap.clearCaps();
                    cap.setExtraRenderBudgetFraction(1.0);
                });
            }
        }
        return removed;
    }

    boolean removeBackgroundGate(BackgroundGate gate, boolean restore) {
        appliedBackground = Double.NaN;
        boolean removed = removeIdentity(backgroundGates, gate);
        if (removed) {
            appliedBackground = Double.NaN;
            if (restore) {
                guard("background-remove-restore",
                        () -> gate.setBackgroundBudgetFraction(1.0));
            }
        }
        return removed;
    }

    boolean removeMaintenanceTask(MaintenanceTask task) {
        return removeIdentity(maintenanceTasks, task);
    }

    int trimmerCount() { return trimmers.size(); }
    int meshingGateCount() { return meshingGates.size(); }
    int distanceCapCount() { return distanceCaps.size(); }
    int backgroundGateCount() { return backgroundGates.size(); }
    int maintenanceTaskCount() { return maintenanceTasks.size(); }

    /** State layer: meshing + distance caps, on transition. */
    void applyState(PressureState state) {
        switch (state) {
            case NORMAL -> {
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-resume", () -> {
                        gate.setPausedExceptVisible(false);
                        gate.setPaused(false);
                        gate.setWorkerCap(MeshingGate.UNCAPPED);
                    });
                }
                for (DistanceCap cap : distanceCaps) {
                    guard("distance-clear", cap::clearCaps);
                }
            }
            case WATCH -> {
                // Cheapest layer only: decision lanes trim caches.
            }
            case PRESSURE -> {
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-worker-cap", () -> {
                        gate.setPausedExceptVisible(false);
                        gate.setPaused(false);
                        int workers = gate.workerCount();
                        gate.setWorkerCap(workers > 1 ? workers - 1 : 2);
                    });
                }
                capDistances(1, 0);
            }
            case CRITICAL -> {
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-pause-except-visible",
                            () -> gate.setPausedExceptVisible(true));
                }
                capDistances(2, 1);
            }
            case EMERGENCY -> {
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-pause", () -> gate.setPaused(true));
                }
                capDistances(3, 2);
            }
        }
        logApplied("state=" + state);
    }

    /**
     * Decision lanes, every tick. Tightening dispatches immediately;
     * loosening (recovery) steps by at most the restore fraction per
     * restore interval. Returns true while any budget is still below
     * its decision target (i.e. recovery is still restoring).
     */
    boolean applyDecision(BehaviorPolicy.Decision decision, long nowMs) {
        if (decision == null || decision.observeOnly()) {
            return false;
        }
        boolean restoring = false;

        // RAM lane: trim caches to the keep-fraction; clear soft
        // caches only on the edge into clearSoft (EMERGENCY), never
        // repeatedly while it stays set.
        if (decision.clearSoftCaches()) {
            if (!appliedClearSoft) {
                appliedClearSoft = true;
                appliedCacheKeep = 0.0;
                for (MemoryTrimmer trimmer : trimmers) {
                    guard("clear-soft-caches", trimmer::clearSoftCaches);
                }
            }
        } else {
            appliedClearSoft = false;
            double next = stepToward(appliedCacheKeep,
                    decision.cacheTrimFraction(), nowMs);
            if (changed(appliedCacheKeep, next)) {
                appliedCacheKeep = next;
                trimAll(next);
            }
            restoring |= appliedCacheKeep < decision.cacheTrimFraction() - EPSILON;
        }

        // CPU lane: defer background work by budget fraction.
        double nextBackground = stepToward(appliedBackground,
                decision.backgroundBudgetFraction(), nowMs);
        if (changed(appliedBackground, nextBackground)) {
            appliedBackground = nextBackground;
            for (BackgroundGate gate : backgroundGates) {
                guard("background-budget", () ->
                        gate.setBackgroundBudgetFraction(nextBackground));
            }
        }
        restoring |= appliedBackground
                < decision.backgroundBudgetFraction() - EPSILON;

        // GPU/frame lane: optional rendering budget only.
        double nextRender = stepToward(appliedExtraRender,
                decision.extraRenderBudgetFraction(), nowMs);
        if (changed(appliedExtraRender, nextRender)) {
            appliedExtraRender = nextRender;
            for (DistanceCap cap : distanceCaps) {
                guard("extra-render-budget", () ->
                        cap.setExtraRenderBudgetFraction(nextRender));
            }
        }
        restoring |= appliedExtraRender
                < decision.extraRenderBudgetFraction() - EPSILON;

        // Chunk-queue lane: order + radius hand-off. Far work is
        // deferred by the owning queue, never dropped or unloaded.
        MeshingGate.ChunkOrder order = switch (decision.chunkOrder()) {
            case FIFO -> MeshingGate.ChunkOrder.FIFO;
            case NEAREST_FIRST -> MeshingGate.ChunkOrder.NEAREST_FIRST;
            case NEAREST_ONLY -> MeshingGate.ChunkOrder.NEAREST_ONLY;
        };
        int radius = decision.chunkPriorityRadiusChunks();
        if (order != appliedChunkOrder || radius != appliedChunkRadius) {
            appliedChunkOrder = order;
            appliedChunkRadius = radius;
            for (MeshingGate gate : meshingGates) {
                guard("chunk-order", () -> gate.setChunkOrder(order, radius));
            }
        }

        // Idle lane: bounded maintenance slices, rate-limited so a
        // long idle does not spin the sampler on housekeeping.
        if (decision.maintenanceAllowed()
                && (lastMaintenanceMs == Long.MIN_VALUE
                        || nowMs - lastMaintenanceMs
                                >= BehaviorPolicy.IDLE_MAINTENANCE_MS)) {
            lastMaintenanceMs = nowMs;
            runMaintenance(decision.maintenanceBudgetMs());
        }

        return restoring;
    }

    private void runMaintenance(long budgetMs) {
        long deadlineNanos = System.nanoTime()
                + Math.max(0L, budgetMs) * 1_000_000L;
        for (MaintenanceTask task : maintenanceTasks) {
            if (System.nanoTime() >= deadlineNanos) {
                break; // slice spent; the rest waits for next idle
            }
            guard("maintenance:" + task.name(),
                    () -> task.runSlice(budgetMs));
        }
    }

    /**
     * One budget step: down immediately, up by at most the restore
     * fraction and only once per restore interval. NaN applied value
     * means a lane just registered: dispatch the target as-is.
     */
    private double stepToward(double applied, double target, long nowMs) {
        double goal = Math.max(0.0, Math.min(1.0, target));
        if (Double.isNaN(applied) || goal <= applied) {
            return goal;
        }
        // Same-timestamp steps are one restore beat for every lane.
        if (lastRestoreMs != Long.MIN_VALUE && nowMs != lastRestoreMs
                && nowMs - lastRestoreMs < restoreIntervalMs) {
            return applied;
        }
        lastRestoreMs = nowMs;
        return Math.min(goal,
                applied + BehaviorPolicy.MAX_RESTORE_STEP_FRACTION);
    }

    private static boolean changed(double applied, double next) {
        return Double.isNaN(applied) || Math.abs(applied - next) > EPSILON;
    }

    /** True while any dispatched budget is still cut below full. */
    boolean budgetsCut() {
        return appliedBackground < 1.0 - EPSILON
                || appliedCacheKeep < 1.0 - EPSILON
                || appliedExtraRender < 1.0 - EPSILON
                || appliedClearSoft;
    }

    double appliedBackground() { return appliedBackground; }
    double appliedCacheKeep() { return appliedCacheKeep; }
    double appliedExtraRender() { return appliedExtraRender; }

    /** Best-effort full restore: fail-open, stop, level unload. */
    void restoreAll() {
        applyState(PressureState.NORMAL);
        appliedClearSoft = false;
        appliedCacheKeep = 1.0;
        trimAll(1.0);
        appliedBackground = 1.0;
        for (BackgroundGate gate : backgroundGates) {
            guard("background-restore",
                    () -> gate.setBackgroundBudgetFraction(1.0));
        }
        appliedExtraRender = 1.0;
        for (DistanceCap cap : distanceCaps) {
            guard("extra-render-restore",
                    () -> cap.setExtraRenderBudgetFraction(1.0));
        }
        appliedChunkOrder = MeshingGate.ChunkOrder.FIFO;
        appliedChunkRadius = MeshingGate.NO_RADIUS_LIMIT;
        for (MeshingGate gate : meshingGates) {
            guard("chunk-order-restore", () -> gate.setChunkOrder(
                    MeshingGate.ChunkOrder.FIFO,
                    MeshingGate.NO_RADIUS_LIMIT));
        }
        lastRestoreMs = Long.MIN_VALUE;
        lastMaintenanceMs = Long.MIN_VALUE;
    }

    private void trimAll(double fraction) {
        for (MemoryTrimmer trimmer : trimmers) {
            guard("trim->" + fraction,
                    () -> trimmer.trimToFraction(fraction));
        }
    }

    private void capDistances(int entitySteps, int renderSteps) {
        for (DistanceCap cap : distanceCaps) {
            guard("distance-cap", () -> {
                cap.capEntityDistance(entitySteps);
                cap.capRenderDistance(renderSteps);
            });
        }
    }

    private void logApplied(String what) {
        try {
            log.info(MODULE, "action ladder applied " + what
                    + " trimmers=" + trimmers.size()
                    + " meshingGates=" + meshingGates.size()
                    + " distanceCaps=" + distanceCaps.size()
                    + " backgroundGates=" + backgroundGates.size());
        } catch (Throwable ignored) {
        }
    }

    private void guard(String action, Runnable call) {
        try {
            call.run();
        } catch (RuntimeException e) {
            log.warn(MODULE, "action " + action + " failed, module skipped: " + e);
            log.recordThrowable(MODULE + ":" + action, e);
        }
    }
}
