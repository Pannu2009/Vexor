package com.arzh.vexor.logic;

/**
 * What the adapter should do with one mob's AI step this tick.
 *
 * <p>The name {@link #HOLD_AI_STEP} is deliberately honest: NeoForge
 * exposes no per-goal or goal-selector tick event, so the event-based
 * wiring cannot skip only goal evaluation. Holding means the mob's
 * whole AI step (goal scan, running goals, target selector,
 * navigation, controls) does not run this tick. A future mixin-based
 * wiring could skip only the goal scan while running goals continue;
 * that would be a different decision with a different name, not a
 * silent reinterpretation of this one. See lanes/lane12/REPORT.md.
 */
public enum MobGoalDecision {
    /** Run the AI step exactly as vanilla does. */
    RUN(true),
    /** Hold the whole AI step this tick (opt-in throttle only). */
    HOLD_AI_STEP(false);

    private final boolean runAiStep;

    MobGoalDecision(boolean runAiStep) {
        this.runAiStep = runAiStep;
    }

    public boolean shouldRunAiStep() {
        return runAiStep;
    }
}
