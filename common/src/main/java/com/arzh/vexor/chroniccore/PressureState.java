package com.arzh.vexor.chroniccore;

/**
 * The five ChronicBrain pressure states, shared by every Chronic memory
 * module so all lanes speak the same language.
 *
 * <p>Entry thresholds are pressure scores (0-100). A state is left only
 * when the score falls {@link #HYSTERESIS_POINTS} below its entry
 * threshold, so the machine never flaps on a borderline score.
 */
public enum PressureState {
    NORMAL(0),
    WATCH(55),
    PRESSURE(70),
    CRITICAL(85),
    EMERGENCY(95);

    /** Points below entry that a score must fall before stepping down. */
    public static final int HYSTERESIS_POINTS = 10;

    private final int enterScore;

    PressureState(int enterScore) {
        this.enterScore = enterScore;
    }

    /** Score at which this state is entered, before aggressiveness shift. */
    public int enterScore() {
        return enterScore;
    }

    /** Entry score after an aggressiveness shift, clamped to 1..100. */
    public int enterScore(int shift) {
        if (this == NORMAL) {
            return 0;
        }
        return clampScore(enterScore + shift);
    }

    /** Score below which this state may be left (one step down). */
    public int exitScore(int shift) {
        if (this == NORMAL) {
            return 0;
        }
        return Math.max(0, enterScore(shift) - HYSTERESIS_POINTS);
    }

    /** The next more severe state, or this state if already EMERGENCY. */
    public PressureState up() {
        PressureState[] all = values();
        return all[Math.min(all.length - 1, ordinal() + 1)];
    }

    /** The next less severe state, or this state if already NORMAL. */
    public PressureState down() {
        return values()[Math.max(0, ordinal() - 1)];
    }

    /** Highest state whose entry threshold the score reaches. */
    public static PressureState forScore(int score, int shift) {
        int s = clampScore(score);
        PressureState result = NORMAL;
        for (PressureState state : values()) {
            if (s >= state.enterScore(shift)) {
                result = state;
            }
        }
        return result;
    }

    public static int clampScore(int score) {
        return Math.max(0, Math.min(100, score));
    }
}
