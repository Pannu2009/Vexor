package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.Aggressiveness;

/**
 * ChronicBrain settings. Automatic by default; if a player has to tune
 * it, the design failed. Maps to config keys:
 * {@code chronicbrain.enabled}, {@code chronicbrain.aggressiveness},
 * {@code chronicbrain.heap_budget_mb}.
 *
 * @param enabled          master switch
 * @param aggressiveness   threshold shift level
 * @param heapBudgetMb     optional manual heap ceiling, 0 = auto-detect
 * @param observeOnly      sample/score/log only, dispatch no actions
 *                         (build step 1: measurement before wiring)
 * @param sampleIntervalMs sampling period, design value 250 ms
 * @param dwellMs          minimum time per state, design value 5 s
 * @param summaryIntervalMs rate limit for the WATCH+ summary log line
 */
public record BrainConfig(
        boolean enabled,
        Aggressiveness aggressiveness,
        int heapBudgetMb,
        boolean observeOnly,
        long sampleIntervalMs,
        long dwellMs,
        long summaryIntervalMs) {

    public BrainConfig {
        if (aggressiveness == null) {
            aggressiveness = Aggressiveness.BALANCED;
        }
        heapBudgetMb = Math.max(0, heapBudgetMb);
        sampleIntervalMs = clamp(sampleIntervalMs, 50L, 10_000L);
        dwellMs = clamp(dwellMs, 0L, 60_000L);
        summaryIntervalMs = clamp(summaryIntervalMs, 1_000L, 3_600_000L);
    }

    /** Safe defaults: on, balanced, auto heap, observe-only first. */
    public static BrainConfig defaults() {
        return new BrainConfig(true, Aggressiveness.BALANCED, 0, true,
                250L, 5_000L, 60_000L);
    }

    public BrainConfig withObserveOnly(boolean observe) {
        return new BrainConfig(enabled, aggressiveness, heapBudgetMb, observe,
                sampleIntervalMs, dwellMs, summaryIntervalMs);
    }

    public BrainConfig withAggressiveness(Aggressiveness level) {
        return new BrainConfig(enabled, level, heapBudgetMb, observeOnly,
                sampleIntervalMs, dwellMs, summaryIntervalMs);
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }
}
