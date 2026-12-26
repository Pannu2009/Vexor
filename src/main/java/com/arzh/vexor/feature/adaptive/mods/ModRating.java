/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.List;

/** Per-mod impact rating. Score 0 (lightest) to 100 (heaviest); grade A is lightest. */
public record ModRating(ModInfo mod, int score, Grade grade, Confidence confidence,
                        Advice advice, List<String> reasons) {

    public enum Grade {
        A, B, C, D, E;
        public static Grade fromScore(int score) {
            if (score <= 15) return A;
            if (score <= 30) return B;
            if (score <= 50) return C;
            if (score <= 70) return D;
            return E;
        }
    }

    public enum Confidence { LOW, MEDIUM, HIGH }

    /** Advisory only. VEXOR never disables a mod on the player's behalf. */
    public enum Advice { KEEP, REVIEW, CONSIDER_DISABLING }

    public ModRating {
        score = Math.max(0, Math.min(100, score));
        grade = grade == null ? Grade.fromScore(score) : grade;
        confidence = confidence == null ? Confidence.LOW : confidence;
        advice = advice == null ? Advice.KEEP : advice;
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}
