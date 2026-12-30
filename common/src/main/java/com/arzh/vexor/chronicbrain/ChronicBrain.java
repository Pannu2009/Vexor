package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.BackgroundGate;
import com.arzh.vexor.chroniccore.ChronicLog;
import com.arzh.vexor.chroniccore.DistanceCap;
import com.arzh.vexor.chroniccore.MaintenanceTask;
import com.arzh.vexor.chroniccore.MemoryTrimmer;
import com.arzh.vexor.chroniccore.MeshingGate;
import com.arzh.vexor.chroniccore.MetricsSnapshot;
import com.arzh.vexor.chroniccore.PressureListener;
import com.arzh.vexor.chroniccore.PressureScore;
import com.arzh.vexor.chroniccore.PressureState;
import com.arzh.vexor.chroniccore.PressureStateMachine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * Automatic memory-pressure manager: sample every 250 ms, score
 * 0-100, drive the hysteresis machine
 * (NORMAL/WATCH/PRESSURE/CRITICAL/EMERGENCY, entered at score
 * thresholds and left only below threshold-minus-hysteresis after a
 * dwell), shed load through the owning modules' interfaces cheapest
 * first, then restore gradually through the RECOVERY phase (see
 * {@link #phase()}). {@link BehaviorPolicy} decides each tick;
 * {@link ActionLadder} applies the decision to real lanes: RAM cache
 * trim, CPU background defer, chunk-queue prioritisation,
 * extra-render budget, idle maintenance, stepwise recovery restore.
 *
 * <p>Safety contract:
 * <ul>
 *   <li>Never discards gameplay state, never rewrites saved settings,
 *       never calls {@code System.gc()}.</li>
 *   <li>Observe-only by default: sample, score, state, log — no
 *       actions dispatched until the config says so.</li>
 *   <li>Fail-open: an internal fault disables the brain for the
 *       session, best-effort restores caps, logs through the
 *       DebugModule-shaped hook, and the game continues untouched.
 *       A throwing module/listener is isolated instead of fatal.</li>
 *   <li>Logging is rate-limited: state changes and actions, plus one
 *       summary line per interval while in WATCH or above.</li>
 * </ul>
 *
 * <p>Drive {@link #tick(long)} from one low-priority timer thread;
 * it is not thread-safe by design.
 */
public final class ChronicBrain {

    public static final String MODULE = "ChronicBrain";
    private static final int HISTORY_LIMIT = 64;

    /**
     * Operator-facing phase: the pressure state, except RECOVERY
     * while the state has stepped down from PRESSURE or above and
     * cut budgets are still being restored step by step. RECOVERY
     * ends when the state reaches NORMAL and every budget is back
     * at full. EMERGENCY remains the last-resort state above
     * CRITICAL (clear soft caches, pause meshing).
     */
    public enum BrainPhase {
        NORMAL, WATCH, PRESSURE, CRITICAL, EMERGENCY, RECOVERY
    }

    private final BrainConfig config;
    private final MetricsSource source;
    private final ChronicLog log;
    private final PressureStateMachine machine;
    private final ActionLadder ladder;
    private final List<PressureListener> listeners = new ArrayList<>();
    private final Deque<PressureStateMachine.Transition> history = new ArrayDeque<>();

    private volatile boolean disabled;
    private volatile boolean running;
    private volatile int lastScore;
    private volatile int peakScore;
    private volatile MetricsSnapshot lastSnapshot;
    private volatile BehaviorPolicy.Decision lastBehavior;
    private PressureState previousTickState = PressureState.NORMAL;
    private long lastSummaryMs = Long.MIN_VALUE;
    private volatile HostSignals hostSignals;
    private volatile boolean recovering;
    private volatile boolean restoring;

    private ChronicBrain(Builder builder) {
        this.config = builder.config;
        this.source = builder.source;
        this.log = builder.log;
        this.machine = new PressureStateMachine(
                config.aggressiveness(), config.dwellMs());
        this.hostSignals = builder.hostSignals;
        this.ladder = new ActionLadder(builder.trimmers, builder.meshingGates,
                builder.distanceCaps, builder.backgroundGates,
                builder.maintenanceTasks, config.dwellMs(), log);
        this.listeners.addAll(builder.listeners);
    }

    public static Builder builder(BrainConfig config, MetricsSource source) {
        return new Builder(config, source);
    }

    public static final class Builder {
        private final BrainConfig config;
        private final MetricsSource source;
        private ChronicLog log = ChronicLog.NOOP;
        private final List<MemoryTrimmer> trimmers = new ArrayList<>();
        private final List<MeshingGate> meshingGates = new ArrayList<>();
        private final List<DistanceCap> distanceCaps = new ArrayList<>();
        private final List<BackgroundGate> backgroundGates = new ArrayList<>();
        private final List<MaintenanceTask> maintenanceTasks = new ArrayList<>();
        private final List<PressureListener> listeners = new ArrayList<>();
        private HostSignals hostSignals = HostSignals.NONE;

        private Builder(BrainConfig config, MetricsSource source) {
            this.config = config == null ? BrainConfig.defaults() : config;
            this.source = java.util.Objects.requireNonNull(source, "source");
        }

        public Builder log(ChronicLog log) {
            this.log = log == null ? ChronicLog.NOOP : log;
            return this;
        }

        public Builder trimmer(MemoryTrimmer trimmer) {
            if (trimmer != null) {
                trimmers.add(trimmer);
            }
            return this;
        }

        public Builder meshingGate(MeshingGate gate) {
            if (gate != null) {
                meshingGates.add(gate);
            }
            return this;
        }

        public Builder distanceCap(DistanceCap cap) {
            if (cap != null) {
                distanceCaps.add(cap);
            }
            return this;
        }

        public Builder backgroundGate(BackgroundGate gate) {
            if (gate != null) {
                backgroundGates.add(gate);
            }
            return this;
        }

        public Builder maintenanceTask(MaintenanceTask task) {
            if (task != null) {
                maintenanceTasks.add(task);
            }
            return this;
        }

        /** CPU/GPU/idle signals for the behavior table. */
        public Builder hostSignals(HostSignals signals) {
            this.hostSignals = signals == null ? HostSignals.NONE : signals;
            return this;
        }

        public Builder listener(PressureListener listener) {
            if (listener != null) {
                listeners.add(listener);
            }
            return this;
        }

        public ChronicBrain build() {
            return new ChronicBrain(this);
        }
    }

    /** Boot line, DebugModule style. Call once after construction. */
    public synchronized void start() {
        if (running) return;
        running = true;
        log.info(MODULE, "Module ChronicBrain loaded enabled=" + config.enabled()
                + " aggressiveness=" + config.aggressiveness()
                + " observeOnly=" + config.observeOnly()
                + " heapBudgetMb=" + (config.heapBudgetMb() > 0
                        ? config.heapBudgetMb() : "auto"));
    }

    /**
     * One sample/score/state cycle. Returns the transition if the
     * state changed. Safe to call when disabled: it does nothing.
     */
    public Optional<PressureStateMachine.Transition> tick(long nowMs) {
        if (disabled || !running || !config.enabled()) {
            return Optional.empty();
        }
        try {
            MetricsSnapshot snapshot = source.sample(nowMs);
            PressureScore.Breakdown breakdown = PressureScore.breakdown(snapshot);
            lastSnapshot = snapshot;
            lastScore = breakdown.score();
            peakScore = Math.max(peakScore, lastScore);

            Optional<PressureStateMachine.Transition> transition =
                    machine.update(lastScore, nowMs);
            // Behavior table: pure decision, then ActionLadder
            // applies it to the real lanes (unless observe-only).
            BehaviorPolicy.Inputs inputs = BehaviorPolicy.Inputs
                    .fromSnapshot(snapshot, machine.state(),
                            previousTickState, config.observeOnly())
                    .withCpuRatio(safeCpuRatio())
                    .withGpuRatio(safeGpuRatio())
                    .withIdleMs(safeIdleMs());
            lastBehavior = BehaviorPolicy.decide(inputs);
            previousTickState = machine.state();
            transition.ifPresent(t -> onTransition(t, snapshot, breakdown));
            if (!config.observeOnly()) {
                restoring = ladder.applyDecision(lastBehavior, nowMs);
            }
            updateRecovery();
            maybeSummary(nowMs, snapshot, breakdown);
            return transition;
        } catch (Throwable e) {
            failOpen(nowMs, e);
            return Optional.empty();
        }
    }

    private void onTransition(PressureStateMachine.Transition t,
                              MetricsSnapshot snapshot,
                              PressureScore.Breakdown breakdown) {
        synchronized (history) {
            history.addLast(t);
            while (history.size() > HISTORY_LIMIT) history.removeFirst();
        }
        log.info(MODULE, t.from() + " -> " + t.to() + " " + breakdown.describe()
                + " " + snapshot.describe()
                + (lastBehavior != null ? " " + lastBehavior.describe() : "")
                + (config.observeOnly() ? " (observe-only, no actions)" : ""));

        if (t.to() == PressureState.EMERGENCY) {
            // Pre-crash snapshot before any last-resort action, so the
            // log shows the pressure even if the process dies.
            log.warn(MODULE, "EMERGENCY snapshot " + snapshotText());
        }
        if (!config.observeOnly()) {
            ladder.applyState(t.to());
        }
        if (!t.escalating()
                && t.from().ordinal() >= PressureState.PRESSURE.ordinal()) {
            recovering = true;
        }
        if (t.escalating()) {
            recovering = false;
        }
        List<PressureListener> current;
        synchronized (listeners) {
            current = List.copyOf(listeners);
        }
        for (PressureListener listener : current) {
            try {
                listener.onPressureChange(t.from(), t.to(), snapshot, t.score());
            } catch (RuntimeException e) {
                log.warn(MODULE, "pressure listener failed, isolated: " + e);
                log.recordThrowable(MODULE + ":listener", e);
            }
        }
    }

    private void maybeSummary(long nowMs, MetricsSnapshot snapshot,
                              PressureScore.Breakdown breakdown) {
        if (machine.state() == PressureState.NORMAL) {
            return;
        }
        if (lastSummaryMs != Long.MIN_VALUE
                && nowMs - lastSummaryMs < config.summaryIntervalMs()) {
            return;
        }
        lastSummaryMs = nowMs;
        log.info(MODULE, "summary state=" + machine.state() + " "
                + breakdown.describe() + " " + snapshot.describe()
                + (lastBehavior != null ? " " + lastBehavior.describe() : ""));
    }

    private void failOpen(long nowMs, Throwable cause) {
        disabled = true;
        if (!config.observeOnly()) {
            try { ladder.restoreAll(); } catch (Throwable ignored) {}
        }
        try { machine.reset(nowMs); } catch (Throwable ignored) {}
        previousTickState = PressureState.NORMAL;
        recovering = false;
        restoring = false;
        try {
            log.error(MODULE, "internal fault, ChronicBrain disabled for this "
                    + "session (fail-open, game untouched): " + cause);
            log.recordThrowable(MODULE, cause);
        } catch (Throwable ignored) {}
    }

    /** Idempotent stop: restore caps, reset state, tick becomes no-op. */
    public synchronized void stop() {
        if (!running) return;
        running = false;
        if (!config.observeOnly()) {
            try { ladder.restoreAll(); } catch (Throwable ignored) {}
        }
        try { machine.reset(System.currentTimeMillis()); } catch (Throwable ignored) {}
        previousTickState = PressureState.NORMAL;
        recovering = false;
        restoring = false;
    }

    public boolean isRunning() { return running; }

    /** Level unload: restore caps and reset pressure state. */
    public void onLevelUnload() {
        if (!config.observeOnly()) {
            try { ladder.restoreAll(); } catch (Throwable ignored) {}
        }
        try { machine.reset(System.currentTimeMillis()); } catch (Throwable ignored) {}
        previousTickState = PressureState.NORMAL;
        recovering = false;
        restoring = false;
        lastSummaryMs = Long.MIN_VALUE;
    }

    // ---- live lane registration (host lanes may start later) ----

    public void registerTrimmer(MemoryTrimmer trimmer) {
        ladder.addTrimmer(trimmer);
    }

    public void registerMeshingGate(MeshingGate gate) {
        ladder.addMeshingGate(gate);
    }

    public void registerDistanceCap(DistanceCap cap) {
        ladder.addDistanceCap(cap);
    }

    public void registerBackgroundGate(BackgroundGate gate) {
        ladder.addBackgroundGate(gate);
    }

    public void registerMaintenanceTask(MaintenanceTask task) {
        ladder.addMaintenanceTask(task);
    }

    public void registerListener(PressureListener listener) {
        if (listener != null) {
            synchronized (listeners) {
                listeners.add(listener);
            }
        }
    }

    /** Attach/replace CPU/GPU/idle host signals. Null = none. */
    public void setHostSignals(HostSignals signals) {
        hostSignals = signals == null ? HostSignals.NONE : signals;
    }

    private void updateRecovery() {
        if (machine.state() == PressureState.NORMAL
                && !restoring && !ladder.budgetsCut()) {
            recovering = false;
        }
    }

    /** Current phase, RECOVERY while budgets restore after a step-down. */
    public BrainPhase phase() {
        if (recovering && (machine.state() != PressureState.NORMAL
                || restoring || ladder.budgetsCut())) {
            return BrainPhase.RECOVERY;
        }
        return switch (machine.state()) {
            case NORMAL -> BrainPhase.NORMAL;
            case WATCH -> BrainPhase.WATCH;
            case PRESSURE -> BrainPhase.PRESSURE;
            case CRITICAL -> BrainPhase.CRITICAL;
            case EMERGENCY -> BrainPhase.EMERGENCY;
        };
    }

    public boolean isRecovering() {
        return phase() == BrainPhase.RECOVERY;
    }

    // Host signal reads are isolated like the sampler's: a broken
    // host reads as UNKNOWN and never takes the brain down.
    private double safeCpuRatio() {
        try {
            return hostSignals.cpuRatio();
        } catch (RuntimeException e) {
            return -1.0;
        }
    }

    private double safeGpuRatio() {
        try {
            return hostSignals.gpuRatio();
        } catch (RuntimeException e) {
            return -1.0;
        }
    }

    private long safeIdleMs() {
        try {
            return Math.max(0L, hostSignals.idleMs());
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    public PressureState state() {
        return machine.state();
    }

    public int lastScore() {
        return lastScore;
    }

    public int peakScore() {
        return peakScore;
    }

    public boolean isDisabled() {
        return disabled;
    }

    public BrainConfig config() {
        return config;
    }

    public Optional<MetricsSnapshot> lastSnapshot() {
        return Optional.ofNullable(lastSnapshot);
    }

    /**
     * Latest behavior-table decision, if a tick has run. The brain
     * itself applies it through ActionLadder unless observe-only;
     * host lanes that poll (chunk order, extra render) read it on
     * their own thread and apply it there.
     */
    public Optional<BehaviorPolicy.Decision> lastBehavior() {
        return Optional.ofNullable(lastBehavior);
    }

    /** Recent transitions, oldest first, for the crash dump section. */
    public List<PressureStateMachine.Transition> history() {
        synchronized (history) { return List.copyOf(history); }
    }

    /**
     * Crash-dump section: current state, peak score, last signals and
     * the recent state history, so DebugModule's verdict can tell
     * whether pressure was rising or falling at crash time.
     */
    public String snapshotText() {
        StringBuilder out = new StringBuilder();
        out.append("phase=").append(phase())
                .append(" state=").append(machine.state())
                .append(" score=").append(lastScore)
                .append(" peakScore=").append(peakScore)
                .append(" disabled=").append(disabled)
                .append(" observeOnly=").append(config.observeOnly());
        if (lastSnapshot != null) {
            out.append(' ').append(lastSnapshot.describe());
        }
        if (lastBehavior != null) {
            out.append(' ').append(lastBehavior.describe());
        }
        out.append(" history=[");
        boolean first = true;
        for (PressureStateMachine.Transition t : history) {
            if (!first) {
                out.append(", ");
            }
            first = false;
            out.append(t.from()).append("->").append(t.to())
                    .append('@').append(t.score());
        }
        return out.append(']').toString();
    }
}
