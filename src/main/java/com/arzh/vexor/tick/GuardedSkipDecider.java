package com.arzh.vexor.tick;

import java.util.Objects;
import java.util.function.BiFunction;

/**
 * Fail-open wrapper around a decision function. Any exception trips the
 * gate: that call and every later call return {@link SkipDecision#RUN_BOTH}
 * until {@link #reset()} is called explicitly. The failure is counted;
 * logging once is the caller's job via {@link #tripped()} transition
 * observed through the return of {@link #decide} plus counters.
 */
public final class GuardedSkipDecider {

    private final BiFunction<EntityFacts, Long, SkipDecision> delegate;
    private final SkipCounters counters;
    private volatile boolean tripped;

    public GuardedSkipDecider(TickCoordinator coordinator) {
        Objects.requireNonNull(coordinator, "coordinator");
        this.delegate = coordinator::decide;
        this.counters = coordinator.counters();
    }

    /** Visible for tests: wrap any decision function. */
    GuardedSkipDecider(BiFunction<EntityFacts, Long, SkipDecision> delegate,
                       SkipCounters counters) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.counters = Objects.requireNonNull(counters, "counters");
    }

    public SkipDecision decide(EntityFacts facts, long nowTick) {
        if (tripped) {
            counters.recordFailOpen();
            return SkipDecision.RUN_BOTH;
        }
        try {
            SkipDecision decision = delegate.apply(facts, nowTick);
            if (decision == null) {
                throw new IllegalStateException("delegate returned null");
            }
            return decision;
        } catch (Throwable failure) {
            tripped = true;
            counters.recordFailOpen();
            return SkipDecision.RUN_BOTH;
        }
    }

    public boolean tripped() {
        return tripped;
    }

    /** Re-arm after the caller has logged and chosen to retry. */
    public void reset() {
        tripped = false;
    }
}
