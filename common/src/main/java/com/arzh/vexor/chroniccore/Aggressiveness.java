package com.arzh.vexor.chroniccore;

import java.util.Locale;

/**
 * How early ChronicBrain starts shedding load.
 *
 * <p>Each level shifts every state entry threshold: GENTLE acts later
 * (higher thresholds, quality first), SURVIVAL acts earlier (lower
 * thresholds, for machines at or below the low-end laptop class).
 *
 * <p>Note: memorygovernor-DESIGN.md section 7 lists the shifts as
 * "-7 / 0 / +7" for gentle/balanced/survival, which reads backwards
 * against the names and section 12's low-RAM survival intent. This enum
 * implements the name-consistent direction; flip the two signs here if
 * the design text is taken literally.
 */
public enum Aggressiveness {
    GENTLE(7),
    BALANCED(0),
    SURVIVAL(-7);

    private final int thresholdShift;

    Aggressiveness(int thresholdShift) {
        this.thresholdShift = thresholdShift;
    }

    /** Points added to every entry threshold. */
    public int thresholdShift() {
        return thresholdShift;
    }

    /** Parses config text; unknown or null values fall back to BALANCED. */
    public static Aggressiveness parse(String text) {
        if (text == null) {
            return BALANCED;
        }
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BALANCED;
        }
    }
}
