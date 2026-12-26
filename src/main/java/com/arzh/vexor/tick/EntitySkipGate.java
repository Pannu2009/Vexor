package com.arzh.vexor.tick;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lane 10 wiring gate around {@link GuardedSkipDecider}: one gate per
 * side/purpose (server tick, client render), each with its own
 * coordinator, because {@link TickCoordinator} is not thread-safe and a
 * decision call spends budget and moves counters. Calling one shared
 * coordinator from both the tick event and the render event would
 * double-count and race; two gates do not.
 *
 * <p>Opt-in, default OFF: a gate built from
 * {@link SkipSettings#disabledByDefault()} (or any settings with
 * {@code enabled == false}) answers "run" without touching the
 * coordinator at all, so the event handlers can return before building
 * any per-entity facts. Enabling is the caller's explicit config act;
 * nothing here is preset-driven.
 *
 * <p>Fail-open: the guarded decider already returns
 * {@link SkipDecision#RUN_BOTH} and trips on any delegate failure; this
 * gate additionally never throws to its caller. A tripped gate keeps
 * running everything until {@link #resetAfterFailure()} (config reload /
 * level load), it does not silently re-arm per tick.
 *
 * <p>Mode: a {@link Mode#TICK} gate only ever vetoes ticking, a
 * {@link Mode#RENDER} gate only ever vetoes rendering. The two config
 * switches ({@code throttle.entity_ticks} /
 * {@code throttle.skip_distant_entity_render} in HostConfig) therefore
 * stay independent even though one coordinator computes both halves.
 */
public final class EntitySkipGate {

    public enum Mode { TICK, RENDER }

    private final Mode mode;
    private final SkipSettings settings;
    private final TickCoordinator coordinator;
    private final GuardedSkipDecider decider;

    private final AtomicLong evaluated = new AtomicLong();
    private final AtomicLong vetoed = new AtomicLong();
    private final AtomicLong adapterExempt = new AtomicLong();
    private final AtomicLong handlerFailures = new AtomicLong();

    public EntitySkipGate(Mode mode, SkipSettings settings) {
        this.mode = Objects.requireNonNull(mode, "mode");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.coordinator = new TickCoordinator(settings);
        this.decider = new GuardedSkipDecider(coordinator);
    }

    /** Gate that can never skip: the shipped default. */
    public static EntitySkipGate disabled(Mode mode) {
        return new EntitySkipGate(mode, SkipSettings.disabledByDefault());
    }

    public Mode mode() {
        return mode;
    }

    public boolean enabled() {
        return settings.enabled();
    }

    public SkipSettings settings() {
        return settings;
    }

    /**
     * True if this entity may tick now. Always true when disabled, when
     * this is a render gate, on adapter exemption, and on any failure.
     */
    public boolean shouldTick(EntityFacts facts, boolean adapterExemptFlag,
                              long nowTick) {
        if (mode != Mode.TICK || !enabled()) {
            return true;
        }
        if (adapterExemptFlag) {
            adapterExempt.incrementAndGet();
            return true;
        }
        evaluated.incrementAndGet();
        boolean run = decider.decide(facts, nowTick).shouldTick();
        if (!run) {
            vetoed.incrementAndGet();
        }
        return run;
    }

    /** Render twin of {@link #shouldTick}. */
    public boolean shouldRender(EntityFacts facts, boolean adapterExemptFlag,
                                long nowTick) {
        if (mode != Mode.RENDER || !enabled()) {
            return true;
        }
        if (adapterExemptFlag) {
            adapterExempt.incrementAndGet();
            return true;
        }
        evaluated.incrementAndGet();
        boolean run = decider.decide(facts, nowTick).shouldRender();
        if (!run) {
            vetoed.incrementAndGet();
        }
        return run;
    }

    /** Count a failure caught by an event handler around this gate. */
    public void recordHandlerFailure() {
        handlerFailures.incrementAndGet();
    }

    /** True once the guarded decider has tripped (fail-open latched). */
    public boolean tripped() {
        return decider.tripped();
    }

    /** Re-arm after logging; intended for config reload / level load. */
    public void resetAfterFailure() {
        decider.reset();
    }

    /** Coordinator counters (decided/ran/skipped/exempt/budget/fail-open). */
    public SkipCounters coordinatorCounters() {
        return coordinator.counters();
    }

    public Snapshot snapshot() {
        SkipCounters c = coordinator.counters();
        return new Snapshot(mode, enabled(), tripped(),
                evaluated.get(), vetoed.get(), adapterExempt.get(),
                handlerFailures.get(), c.decided(), c.ranBoth(),
                c.skippedTick(), c.skippedRender(), c.exemptRuns(),
                c.budgetSkips(), c.failOpens());
    }

    /** Immutable diagnostics view; safe to read from any thread. */
    public record Snapshot(Mode mode, boolean enabled, boolean tripped,
                           long evaluated, long vetoed, long adapterExempt,
                           long handlerFailures, long decided, long ranBoth,
                           long skippedTick, long skippedRender,
                           long exemptRuns, long budgetSkips, long failOpens) {

        public String describe() {
            return "entitySkip[" + mode + " enabled=" + enabled
                    + " tripped=" + tripped
                    + " evaluated=" + evaluated
                    + " vetoed=" + vetoed
                    + " adapterExempt=" + adapterExempt
                    + " handlerFailures=" + handlerFailures
                    + " decided=" + decided
                    + " ranBoth=" + ranBoth
                    + " skippedTick=" + skippedTick
                    + " skippedRender=" + skippedRender
                    + " exemptRuns=" + exemptRuns
                    + " budgetSkips=" + budgetSkips
                    + " failOpens=" + failOpens + "]";
        }
    }
}
