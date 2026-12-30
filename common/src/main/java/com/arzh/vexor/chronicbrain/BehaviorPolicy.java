package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.MetricsSnapshot;
import com.arzh.vexor.chroniccore.PressureState;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Phase 5 behavior table as a pure decision policy: given the current
 * pressure state plus whatever host signals are known, say how each
 * optional-work lane should behave. It decides only — it never applies
 * anything, never touches gameplay state (entities, blocks, player,
 * saved settings), and has no I/O, clock, or mutable state, so the same
 * inputs always produce the same decision and it is trivially testable.
 *
 * <p>The table (see {@code docs/behavior-table.md} for the full form):
 * <ul>
 *   <li>CPU pressure &rarr; defer background work (budget cut, then 0).</li>
 *   <li>RAM pressure &rarr; trim caches to a fraction, clear soft caches
 *       only at EMERGENCY (fractions match {@link ActionLadder}).</li>
 *   <li>GPU / frame pressure &rarr; avoid extra (optional) rendering;
 *       the player's own graphics settings are never rewritten.</li>
 *   <li>Chunk/meshing queue backlog &rarr; nearest-first, then
 *       nearest-only inside a shrinking radius; far work is deferred,
 *       never dropped.</li>
 *   <li>Idle + calm &rarr; bounded, interruptible maintenance slices.</li>
 *   <li>Recovering (state just stepped down) &rarr; restore budgets one
 *       step at a time instead of snapping back to full.</li>
 * </ul>
 *
 * <p>Observe-safe by default: {@link Inputs#defaults()} and
 * {@link #decide(Inputs)} with {@code null} are observe-only, and every
 * {@link Decision} echoes {@code observeOnly} so an applying caller must
 * no-op while it is set. Unknown signals (negative / NaN) never trigger
 * a lane on their own; the pressure state alone still drives the base
 * row of the table.
 */
public final class BehaviorPolicy {

    // Signal thresholds. Queue 50..500 and frame 33..100 ms mirror the
    // PressureScore ramps, so the table and the score agree on "busy".
    public static final double CPU_DEFER_RATIO = 0.85;
    public static final double CPU_SEVERE_RATIO = 0.95;
    public static final double RAM_TRIM_RATIO = 0.85;
    public static final double RAM_SEVERE_RATIO = 0.95;
    public static final double GPU_AVOID_RATIO = 0.85;
    public static final double GPU_SEVERE_RATIO = 0.95;
    public static final double FRAME_AVOID_MS = 50.0;
    public static final double FRAME_SEVERE_MS = 100.0;
    public static final int QUEUE_NEAREST_FIRST = 50;
    public static final int QUEUE_DEFER_FAR = 200;
    public static final int QUEUE_NEAREST_ONLY = 500;
    public static final long IDLE_MAINTENANCE_MS = 30_000L;
    public static final long IDLE_LONG_MS = 300_000L;
    /** Largest budget increase allowed in one recovering step. */
    public static final double MAX_RESTORE_STEP_FRACTION = 0.25;
    /** Chunk radius sentinel: no radius limit, order only. */
    public static final int NO_RADIUS_LIMIT = -1;

    private BehaviorPolicy() {
    }

    /** Why a lane was tightened (or maintenance/recovery was chosen). */
    public enum Reason {
        STATE, CPU, RAM, GPU, FRAME, CHUNK_QUEUE, IDLE, RECOVERING
    }

    /** Primary situation, for logging; lane flags carry the full detail. */
    public enum Mode {
        NORMAL, CPU_PRESSURE, RAM_PRESSURE, GPU_PRESSURE,
        CHUNK_BACKLOG, IDLE, RECOVERING
    }

    /** How queued chunk/meshing work should be ordered. */
    public enum ChunkOrder {
        /** Arrival order; no reprioritisation needed. */
        FIFO,
        /** Nearest chunks first; far work still runs, just later. */
        NEAREST_FIRST,
        /** Only chunks inside the radius run; far work is deferred. */
        NEAREST_ONLY
    }

    /**
     * Policy inputs. Ratios are 0..1; negative or NaN means UNKNOWN and
     * that signal simply does not vote. {@code previousState} is the
     * state at the previous decision (null = same as {@code state});
     * a step down from it is what "recovering" means.
     */
    public record Inputs(
            PressureState state,
            PressureState previousState,
            double cpuRatio,
            double ramRatio,
            double gpuRatio,
            double frameP95Ms,
            int chunkQueueDepth,
            long idleMs,
            boolean observeOnly) {

        public Inputs {
            if (state == null) {
                state = PressureState.NORMAL;
            }
            if (previousState == null) {
                previousState = state;
            }
            cpuRatio = ratio(cpuRatio);
            ramRatio = ratio(ramRatio);
            gpuRatio = ratio(gpuRatio);
            frameP95Ms = Double.isNaN(frameP95Ms) || frameP95Ms < 0
                    ? -1.0 : frameP95Ms;
            chunkQueueDepth = chunkQueueDepth < 0 ? -1 : chunkQueueDepth;
            idleMs = Math.max(0L, idleMs);
        }

        /** Observe-only, all signals unknown, NORMAL: the safe default. */
        public static Inputs defaults() {
            return new Inputs(PressureState.NORMAL, PressureState.NORMAL,
                    -1, -1, -1, -1, -1, 0, true);
        }

        /**
         * Derive what a snapshot knows: RAM is the worse of heap and
         * old-gen occupancy; CPU/GPU/idle stay UNKNOWN until a host
         * supplies them (frame p95 then acts as the rendering proxy).
         */
        public static Inputs fromSnapshot(MetricsSnapshot snapshot,
                                          PressureState state,
                                          PressureState previousState,
                                          boolean observeOnly) {
            if (snapshot == null) {
                return new Inputs(state, previousState,
                        -1, -1, -1, -1, -1, 0, observeOnly);
            }
            double ram = Math.max(known(snapshot.heapRatio()),
                    known(snapshot.oldGenRatio()));
            return new Inputs(state, previousState, -1, ram, -1,
                    snapshot.frameP95Ms(), snapshot.meshingQueueDepth(),
                    0, observeOnly);
        }

        public Inputs withCpuRatio(double value) {
            return new Inputs(state, previousState, value, ramRatio,
                    gpuRatio, frameP95Ms, chunkQueueDepth, idleMs, observeOnly);
        }

        public Inputs withGpuRatio(double value) {
            return new Inputs(state, previousState, cpuRatio, ramRatio,
                    value, frameP95Ms, chunkQueueDepth, idleMs, observeOnly);
        }

        public Inputs withIdleMs(long value) {
            return new Inputs(state, previousState, cpuRatio, ramRatio,
                    gpuRatio, frameP95Ms, chunkQueueDepth, value, observeOnly);
        }

        private static double ratio(double value) {
            return Double.isNaN(value) || value < 0
                    ? -1.0 : Math.min(1.0, value);
        }

        private static double known(double value) {
            return Double.isNaN(value) ? -1.0 : value;
        }
    }

    /**
     * One row of the behavior table, resolved for the given inputs.
     * Budgets are fractions of the lane's normal budget (1 = untouched).
     * {@code cacheTrimFraction} is the fraction caches may keep
     * (1 = no trim, 0 with {@code clearSoftCaches} at EMERGENCY).
     * Nothing here is an instruction to mutate gameplay: deferring,
     * trimming derived caches, skipping optional rendering, reordering
     * a queue, and restoring budgets are all reversible and lossless.
     */
    public record Decision(
            Mode mode,
            boolean observeOnly,
            boolean deferBackgroundWork,
            double backgroundBudgetFraction,
            double cacheTrimFraction,
            boolean clearSoftCaches,
            boolean avoidExtraRendering,
            double extraRenderBudgetFraction,
            ChunkOrder chunkOrder,
            int chunkPriorityRadiusChunks,
            boolean deferFarChunks,
            boolean maintenanceAllowed,
            long maintenanceBudgetMs,
            boolean recovering,
            double restoreBudgetFraction,
            double maxRestoreStepFraction,
            Set<Reason> reasons) {

        public Decision {
            // EnumSet copy keeps declaration order, so describe()
            // renders the same reason list for the same decision.
            reasons = reasons == null || reasons.isEmpty()
                    ? Set.of()
                    : Collections.unmodifiableSet(EnumSet.copyOf(reasons));
        }

        /** One-line log form, DebugModule style. */
        public String describe() {
            return "behavior=" + mode
                    + (observeOnly ? " observe" : "")
                    + " bg=" + pct(backgroundBudgetFraction)
                    + (deferBackgroundWork ? " defer-bg" : "")
                    + " cacheKeep=" + pct(cacheTrimFraction)
                    + (clearSoftCaches ? " clear-soft" : "")
                    + " extraRender=" + pct(extraRenderBudgetFraction)
                    + (avoidExtraRendering ? " avoid-extra-render" : "")
                    + " chunks=" + chunkOrder
                    + (chunkPriorityRadiusChunks >= 0
                            ? "@" + chunkPriorityRadiusChunks : "")
                    + (deferFarChunks ? " defer-far" : "")
                    + (maintenanceAllowed
                            ? " maintenance<=" + maintenanceBudgetMs + "ms" : "")
                    + (recovering
                            ? " recovering restore<=" + pct(restoreBudgetFraction)
                                    + " step<=" + pct(maxRestoreStepFraction)
                            : "")
                    + " reasons=" + reasons;
        }

        private static String pct(double fraction) {
            return Math.round(fraction * 100.0) + "%";
        }
    }

    /** Resolve the behavior table for one set of inputs. Pure. */
    public static Decision decide(Inputs inputs) {
        Inputs in = inputs == null ? Inputs.defaults() : inputs;
        PressureState state = in.state();
        EnumSet<Reason> reasons = EnumSet.noneOf(Reason.class);

        // Base row from the pressure state alone. Cache fractions match
        // ActionLadder so policy and ladder never disagree.
        double background = switch (state) {
            case NORMAL -> 1.0;
            case WATCH -> 0.75;
            case PRESSURE -> 0.25;
            case CRITICAL, EMERGENCY -> 0.0;
        };
        double cacheKeep = switch (state) {
            case NORMAL -> 1.0;
            case WATCH -> 0.75;
            case PRESSURE -> 0.5;
            case CRITICAL -> 0.4;
            case EMERGENCY -> 0.0;
        };
        double extraRender = switch (state) {
            case NORMAL -> 1.0;
            case WATCH -> 0.75;
            case PRESSURE -> 0.5;
            case CRITICAL -> 0.25;
            case EMERGENCY -> 0.0;
        };
        ChunkOrder chunkOrder = switch (state) {
            case NORMAL, WATCH -> ChunkOrder.FIFO;
            case PRESSURE -> ChunkOrder.NEAREST_FIRST;
            case CRITICAL, EMERGENCY -> ChunkOrder.NEAREST_ONLY;
        };
        int radius = switch (state) {
            case NORMAL, WATCH -> NO_RADIUS_LIMIT;
            case PRESSURE -> 8;
            case CRITICAL -> 4;
            case EMERGENCY -> 2;
        };
        boolean clearSoft = state == PressureState.EMERGENCY;
        if (state != PressureState.NORMAL) {
            reasons.add(Reason.STATE);
        }

        // Lane-local signal overrides: a hot signal tightens only its
        // own lane, earlier than the global state would. Budgets only
        // ever move down here (min), never up.
        if (in.cpuRatio() >= CPU_DEFER_RATIO) {
            background = Math.min(background,
                    in.cpuRatio() >= CPU_SEVERE_RATIO ? 0.0 : 0.25);
            reasons.add(Reason.CPU);
        }
        if (in.ramRatio() >= RAM_TRIM_RATIO) {
            cacheKeep = Math.min(cacheKeep,
                    in.ramRatio() >= RAM_SEVERE_RATIO ? 0.4 : 0.5);
            reasons.add(Reason.RAM);
        }
        if (in.gpuRatio() >= GPU_AVOID_RATIO) {
            extraRender = Math.min(extraRender,
                    in.gpuRatio() >= GPU_SEVERE_RATIO ? 0.0 : 0.25);
            reasons.add(Reason.GPU);
        } else if (in.gpuRatio() < 0 && in.frameP95Ms() >= FRAME_AVOID_MS) {
            // No GPU signal: sustained slow frames are the rendering
            // proxy. Milder cut than a real GPU signal, since frame
            // time can also be CPU-bound.
            extraRender = Math.min(extraRender,
                    in.frameP95Ms() >= FRAME_SEVERE_MS ? 0.25 : 0.5);
            reasons.add(Reason.FRAME);
        }
        if (in.chunkQueueDepth() >= QUEUE_NEAREST_FIRST) {
            reasons.add(Reason.CHUNK_QUEUE);
            if (chunkOrder == ChunkOrder.FIFO) {
                chunkOrder = ChunkOrder.NEAREST_FIRST;
            }
            if (in.chunkQueueDepth() >= QUEUE_DEFER_FAR) {
                radius = radius < 0 ? 8 : Math.min(radius, 8);
            }
            if (in.chunkQueueDepth() >= QUEUE_NEAREST_ONLY) {
                chunkOrder = ChunkOrder.NEAREST_ONLY;
                radius = radius < 0 ? 4 : Math.min(radius, 4);
            }
        }

        // Recovering: the state just stepped down. Budgets restore one
        // step (<= MAX_RESTORE_STEP_FRACTION per decision, and the state
        // machine already dwells between steps) instead of snapping to
        // full, so a borderline machine does not thrash its lanes.
        boolean recovering = in.previousState().ordinal() > state.ordinal();
        double restoreBudget = switch (state) {
            case NORMAL -> 1.0;
            case WATCH -> 0.75;
            case PRESSURE -> 0.5;
            case CRITICAL -> 0.25;
            case EMERGENCY -> 0.0;
        };
        if (recovering) {
            reasons.add(Reason.RECOVERING);
            // Ceiling for this step: the new state's restore budget,
            // except the final step into NORMAL, which returns at most
            // (1 - MAX_RESTORE_STEP_FRACTION) before the next decision
            // may lift the ceiling to full. Caches regrow under the
            // same ceiling; it is a cap, not a forced re-trim.
            double stepCap = state == PressureState.NORMAL
                    ? 1.0 - MAX_RESTORE_STEP_FRACTION : restoreBudget;
            background = Math.min(background, stepCap);
            extraRender = Math.min(extraRender, stepCap);
            if (state == PressureState.NORMAL) {
                cacheKeep = Math.min(cacheKeep, stepCap);
            }
        }

        // Idle maintenance: only when calm, not recovering, and no lane
        // is hot. Small interruptible slices; longer idle, longer slice.
        boolean laneHot = reasons.contains(Reason.CPU)
                || reasons.contains(Reason.RAM)
                || reasons.contains(Reason.GPU)
                || reasons.contains(Reason.FRAME)
                || reasons.contains(Reason.CHUNK_QUEUE);
        boolean maintenance = in.idleMs() >= IDLE_MAINTENANCE_MS
                && state == PressureState.NORMAL
                && !recovering && !laneHot;
        long maintenanceMs = 0L;
        if (maintenance) {
            reasons.add(Reason.IDLE);
            maintenanceMs = in.idleMs() >= IDLE_LONG_MS ? 16L : 4L;
        }

        boolean deferBackground = background <= 0.25;
        boolean avoidExtra = extraRender < 1.0;
        boolean deferFar = chunkOrder == ChunkOrder.NEAREST_ONLY
                || (chunkOrder == ChunkOrder.NEAREST_FIRST && radius >= 0);

        Mode mode = primaryMode(state, reasons, maintenance, recovering);
        return new Decision(mode, in.observeOnly(), deferBackground,
                background, cacheKeep, clearSoft, avoidExtra, extraRender,
                chunkOrder, radius, deferFar, maintenance, maintenanceMs,
                recovering, restoreBudget,
                recovering ? MAX_RESTORE_STEP_FRACTION : 0.0, reasons);
    }

    private static Mode primaryMode(PressureState state,
                                    EnumSet<Reason> reasons,
                                    boolean maintenance,
                                    boolean recovering) {
        // Most urgent lane wins the label; flags keep the rest visible.
        if (reasons.contains(Reason.RAM)
                || state == PressureState.EMERGENCY
                || state == PressureState.CRITICAL) {
            return Mode.RAM_PRESSURE;
        }
        if (reasons.contains(Reason.CPU)) {
            return Mode.CPU_PRESSURE;
        }
        if (reasons.contains(Reason.GPU) || reasons.contains(Reason.FRAME)) {
            return Mode.GPU_PRESSURE;
        }
        if (reasons.contains(Reason.CHUNK_QUEUE)) {
            return Mode.CHUNK_BACKLOG;
        }
        if (recovering) {
            return Mode.RECOVERING;
        }
        if (maintenance) {
            return Mode.IDLE;
        }
        return switch (state) {
            case NORMAL -> Mode.NORMAL;
            case WATCH, PRESSURE -> Mode.CPU_PRESSURE;
            case CRITICAL, EMERGENCY -> Mode.RAM_PRESSURE;
        };
    }
}
