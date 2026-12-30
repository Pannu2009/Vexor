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
 */
final class ActionLadder {

    static final String MODULE = "ChronicBrain";
    private static final double EPSILON = 1e-9;

    private final List<MemoryTrimmer> trimmers = new CopyOnWriteArrayList<>();
    private final List<MeshingGate> meshingGates = new CopyOnWriteArrayList<>();
    private final List<DistanceCap> distanceCaps = new CopyOnWriteArrayList<>();
    private final List<BackgroundGate> backgroundGates = new CopyOnWriteArrayList<>();
    private final List<MaintenanceTask> maintenanceTasks = new CopyOnWriteArrayList<>();
    private final ChronicLog log;
    private final long restoreIntervalMs;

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
        this.trimmers.addAll(trimmers);
        this.meshingGates.addAll(meshingGates);
        this.distanceCaps.addAll(distanceCaps);
        this.backgroundGates.addAll(backgroundGates);
        this.maintenanceTasks.addAll(maintenanceTasks);
        this.restoreIntervalMs = Math.max(0L, restoreIntervalMs);
        this.log = log;
    }

    // Live registration: host lanes (ChronicX meshing, distance caps)
    // may attach after the brain starts. CopyOnWrite lists make this
    // safe from any thread; a late lane picks up the current decision
    // on the next tick because dispatch is change-based per lane value
    // and registration resets the dispatched marker for its lane.
    void addTrimmer(MemoryTrimmer trimmer) {
        if (trimmer != null) {
            trimmers.add(trimmer);
            appliedCacheKeep = Double.NaN; // force re-dispatch
            appliedClearSoft = false;
        }
    }

    void addMeshingGate(MeshingGate gate) {
        if (gate != null) {
            meshingGates.add(gate);
            appliedChunkOrder = null; // force re-dispatch
        }
    }

    void addDistanceCap(DistanceCap cap) {
        if (cap != null) {
            distanceCaps.add(cap);
            appliedExtraRender = Double.NaN;
        }
    }

    void addBackgroundGate(BackgroundGate gate) {
        if (gate != null) {
            backgroundGates.add(gate);
            appliedBackground = Double.NaN;
        }
    }

    void addMaintenanceTask(MaintenanceTask task) {
        if (task != null) {
            maintenanceTasks.add(task);
        }
    }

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
