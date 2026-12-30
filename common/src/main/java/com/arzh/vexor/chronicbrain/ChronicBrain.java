package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.ChronicLog;
import com.arzh.vexor.chroniccore.DistanceCap;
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
 * 0-100, drive the five-state hysteresis machine, and (once wired
 * past observe mode) shed load through the owning modules'
 * interfaces, cheapest first, then restore gradually.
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

    private ChronicBrain(Builder builder) {
        this.config = builder.config;
        this.source = builder.source;
        this.log = builder.log;
        this.machine = new PressureStateMachine(
                config.aggressiveness(), config.dwellMs());
        this.ladder = new ActionLadder(builder.trimmers, builder.meshingGates,
                builder.distanceCaps, log);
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
        private final List<PressureListener> listeners = new ArrayList<>();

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
            // Phase 5 behavior table: pure decision, computed and
            // logged/stored only. It applies nothing itself; the
            // ActionLadder remains the only applying path, and in
            // observe-only mode (the default) nothing is dispatched.
            lastBehavior = BehaviorPolicy.decide(BehaviorPolicy.Inputs
                    .fromSnapshot(snapshot, machine.state(),
                            previousTickState, config.observeOnly()));
            previousTickState = machine.state();
            transition.ifPresent(t -> onTransition(t, snapshot, breakdown));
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
            ladder.apply(t.to());
        }
        for (PressureListener listener : listeners) {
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
    }

    public boolean isRunning() { return running; }

    /** Level unload: restore caps and reset pressure state. */
    public void onLevelUnload() {
        if (!config.observeOnly()) {
            try { ladder.restoreAll(); } catch (Throwable ignored) {}
        }
        try { machine.reset(System.currentTimeMillis()); } catch (Throwable ignored) {}
        previousTickState = PressureState.NORMAL;
        lastSummaryMs = Long.MIN_VALUE;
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
     * Latest Phase 5 behavior-table decision, if a tick has run.
     * Advisory only: reading it applies nothing, and while
     * {@code observeOnly} is set no consumer may act on it.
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
        out.append("state=").append(machine.state())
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
