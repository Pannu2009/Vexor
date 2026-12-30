package com.arzh.vexor.chroniccore;

/**
 * Implemented by optional/background work lanes (ChronicLoad pump,
 * ChronicStream pump, prefetch, indexing...). Lets ChronicBrain defer
 * background work under CPU pressure without dropping it: queued work
 * stays queued, it just runs slower (fraction &lt; 1) or not at all
 * (fraction 0) until pressure lifts and the budget is restored.
 *
 * <p>Thread-affinity: calls arrive on the ChronicBrain sampler thread
 * and must be non-blocking hand-offs — in practice a single volatile
 * write that the lane's owning thread reads when it next pumps. Never
 * mutate Minecraft/host state from this callback. Every call is
 * reversible and idempotent; 1.0 is the untouched budget.
 */
@FunctionalInterface
public interface BackgroundGate {

    /** Fraction of the normal background budget allowed, 0..1. */
    void setBackgroundBudgetFraction(double fraction);

    default String name() {
        return getClass().getSimpleName();
    }
}
