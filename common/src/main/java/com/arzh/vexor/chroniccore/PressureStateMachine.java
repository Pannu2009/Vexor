package com.arzh.vexor.chroniccore;

import java.util.Optional;

/**
 * Five-state hysteresis machine over the pressure score.
 *
 * <p>Rules from the design:
 * <ul>
 *   <li>Enter a state at its threshold; leave it only when the score
 *       falls {@link PressureState#HYSTERESIS_POINTS} points below.</li>
 *   <li>Minimum dwell per state (default 5 s) before any further move,
 *       except EMERGENCY, which is entered instantly.</li>
 *   <li>Recovery steps down one state at a time, so caps lift one
 *       layer per step instead of all at once.</li>
 *   <li>Escalation may jump several states at once (a sudden spike
 *       should not have to climb the ladder one rung per dwell).</li>
 * </ul>
 *
 * <p>Not thread-safe: drive it from one sampler thread.
 */
public final class PressureStateMachine {

    public static final long DEFAULT_DWELL_MS = 5_000L;

    /** A state change that just happened. */
    public record Transition(PressureState from, PressureState to, int score, long atMs) {
        public boolean escalating() {
            return to.ordinal() > from.ordinal();
        }
    }

    private final int thresholdShift;
    private final long dwellMs;
    private PressureState state = PressureState.NORMAL;
    private long enteredAtMs;
    private boolean started;

    public PressureStateMachine(Aggressiveness aggressiveness, long dwellMs) {
        this.thresholdShift = aggressiveness == null
                ? 0 : aggressiveness.thresholdShift();
        this.dwellMs = Math.max(0L, dwellMs);
    }

    public PressureStateMachine(Aggressiveness aggressiveness) {
        this(aggressiveness, DEFAULT_DWELL_MS);
    }

    public PressureState state() {
        return state;
    }

    public long enteredAtMs() {
        return enteredAtMs;
    }

    /**
     * Feeds one score sample. Returns the transition if the state
     * changed on this sample.
     */
    public Optional<Transition> update(int rawScore, long nowMs) {
        int score = PressureState.clampScore(rawScore);
        if (!started) {
            // First sample may move immediately; dwell counts from here.
            started = true;
            enteredAtMs = nowMs - dwellMs;
        }
        PressureState target = PressureState.forScore(score, thresholdShift);

        if (target.ordinal() > state.ordinal()) {
            boolean emergency = target == PressureState.EMERGENCY;
            if (emergency || dwellElapsed(nowMs)) {
                return Optional.of(moveTo(target, score, nowMs));
            }
            return Optional.empty();
        }

        if (state != PressureState.NORMAL
                && score < state.exitScore(thresholdShift)
                && dwellElapsed(nowMs)) {
            return Optional.of(moveTo(state.down(), score, nowMs));
        }
        return Optional.empty();
    }

    private boolean dwellElapsed(long nowMs) {
        return nowMs - enteredAtMs >= dwellMs;
    }

    private Transition moveTo(PressureState next, int score, long nowMs) {
        Transition transition = new Transition(state, next, score, nowMs);
        state = next;
        enteredAtMs = nowMs;
        return transition;
    }

    /** Back to NORMAL, e.g. when the brain is disabled fail-open. */
    public void reset(long nowMs) {
        state = PressureState.NORMAL;
        enteredAtMs = nowMs;
        started = true;
    }
}
