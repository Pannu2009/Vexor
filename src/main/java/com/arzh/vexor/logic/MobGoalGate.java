package com.arzh.vexor.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Decision layer for mob goal/AI-step throttling (lane 12), built on
 * the existing {@link TaskThrottle}. Pure Java: no Minecraft types, so
 * the policy is unit-testable without the game. The platform adapter
 * supplies {@link MobGoalFacts} per mob per tick and obeys the
 * returned {@link MobGoalDecision}.
 *
 * <p>Decision order is structural, fail-open first:
 * <ol>
 *   <li>gate disabled (the default) or tripped by an earlier failure
 *       &rarr; {@code RUN}, exactly vanilla;</li>
 *   <li>null/invalid facts &rarr; {@code RUN};</li>
 *   <li>any exemption flag, or hurt inside the hurt window &rarr;
 *       {@code RUN};</li>
 *   <li>inside the near radius &rarr; {@code RUN};</li>
 *   <li>held for {@code maxSkipTicks} already &rarr; {@code RUN}
 *       (forced; bounds starvation, see below);</li>
 *   <li>otherwise {@link TaskThrottle} decides by distance band:
 *       period + phase staggering + per-tick budget.</li>
 * </ol>
 *
 * <p>Why the forced run exists: {@code TaskThrottle} budget overflow
 * returns "not due" for that scheduled tick, and the next chance is a
 * full period later, where the same early-iteration mobs can win the
 * budget again. Without a bound, an unlucky mob could be held
 * indefinitely. Tracking last-run per mob and forcing a run after
 * {@code maxSkipTicks} caps the hold at that many ticks regardless of
 * period or budget. Forced runs do not consume throttle budget; phase
 * staggering spreads last-run ticks, so forced runs should not spike
 * on one tick, and the counters make any spike visible.
 *
 * <p>{@code GoalScheduler} is deliberately not used here: it runs
 * registered tasks under a budget, but an event listener must answer
 * "run or hold this mob, now" inline while the entity tick is in
 * flight; there is no queue to defer vanilla goal work into without a
 * mixin. If a mixin wiring ever queues deferred goal scans as own
 * tasks, {@code GoalScheduler}'s deficit round-robin is the fairness
 * mechanism for that queue. Forcing it into the event path would be
 * decoration, not engineering. See lanes/lane12/REPORT.md.
 *
 * <p>Not thread-safe by design: call from the server tick thread only.
 * Per-mob state is one small entry per tracked mob; the adapter must
 * call {@link #forget(long)} when a mob leaves the level (and
 * {@link #clear()} on server stop) so the map cannot grow without
 * bound across chunk unload/load cycles.
 */
public final class MobGoalGate {

    /** Diagnostic counters. {@code runTotal + heldTotal == decided}. */
    public record Counters(
            long decided,
            long runTotal,
            long heldTotal,
            long disabledRuns,
            long exemptRuns,
            long nearRuns,
            long forcedRuns,
            long periodHolds,
            long budgetHolds,
            long failOpens,
            long throttleEvaluations,
            long throttleDeferrals,
            int trackedMobs) {
    }

    private static final class MobState {
        int periodTicks;
        long lastRunTick;
        boolean seen;
    }

    private final MobGoalSettings settings;
    private final TaskThrottle throttle;
    private final Map<Long, MobState> states = new HashMap<>();
    private boolean enabled;
    private boolean tripped;

    private long decided;
    private long runTotal;
    private long heldTotal;
    private long disabledRuns;
    private long exemptRuns;
    private long nearRuns;
    private long forcedRuns;
    private long periodHolds;
    private long budgetHolds;
    private long failOpens;

    public MobGoalGate(MobGoalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.throttle = new TaskThrottle(settings.budgetPerTick());
        this.enabled = settings.enabled();
        this.throttle.setEnabled(this.enabled);
    }

    public MobGoalSettings settings() {
        return settings;
    }

    public boolean isEnabled() {
        return enabled && !tripped;
    }

    /** True after an internal failure; gate stays open (RUN) until re-armed. */
    public boolean tripped() {
        return tripped;
    }

    /**
     * Explicit opt-in/opt-out, driven by config. Turning the gate on is
     * a deliberate user action, so it also clears a previous trip.
     * Turning it off must be paired with the adapter restoring every
     * held mob; the gate itself holds no game state to restore.
     */
    public void setEnabled(boolean value) {
        enabled = value;
        if (value) {
            tripped = false;
        }
        throttle.setEnabled(value && !tripped);
    }

    /**
     * Decide for one mob at {@code nowTick}. Never throws: null or
     * invalid facts, and any internal failure, fail open to
     * {@link MobGoalDecision#RUN} (a failure also trips the gate so
     * later calls run vanilla until explicitly re-enabled).
     */
    public MobGoalDecision decide(MobGoalFacts facts, long nowTick) {
        decided++;
        try {
            return decideInner(facts, nowTick);
        } catch (Throwable failure) {
            tripped = true;
            throttle.setEnabled(false);
            failOpens++;
            runTotal++;
            return MobGoalDecision.RUN;
        }
    }

    private MobGoalDecision decideInner(MobGoalFacts facts, long nowTick) {
        if (facts == null) {
            failOpens++;
            runTotal++;
            return MobGoalDecision.RUN;
        }
        MobState state = states.computeIfAbsent(facts.entityKey(),
                key -> new MobState());

        if (!isEnabled()) {
            disabledRuns++;
            return run(state, nowTick);
        }
        double distSq = facts.distanceSquared();
        if (Double.isNaN(distSq) || distSq < 0.0) {
            failOpens++;
            return run(state, nowTick);
        }
        if (facts.hasExemptionFlag()
                || facts.recentlyHurt(nowTick, settings.hurtWindowTicks())) {
            exemptRuns++;
            return run(state, nowTick);
        }
        double nearSq = settings.nearRadiusBlocks() * settings.nearRadiusBlocks();
        if (distSq <= nearSq) {
            nearRuns++;
            return run(state, nowTick);
        }
        if (!state.seen) {
            // First sighting always runs: registration must not cause a
            // mob to be held before it has ever ticked under the gate.
            registerBand(facts.entityKey(), state, distSq);
            return run(state, nowTick);
        }
        if (nowTick < state.lastRunTick
                || nowTick - state.lastRunTick >= settings.maxSkipTicks()) {
            forcedRuns++;
            return run(state, nowTick);
        }

        registerBand(facts.entityKey(), state, distSq);
        long deferralsBefore = throttle.deferrals();
        if (throttle.due(facts.entityKey(), nowTick)) {
            return run(state, nowTick);
        }
        heldTotal++;
        if (throttle.deferrals() > deferralsBefore) {
            budgetHolds++;
        } else {
            periodHolds++;
        }
        return MobGoalDecision.HOLD_AI_STEP;
    }

    private MobGoalDecision run(MobState state, long nowTick) {
        state.seen = true;
        state.lastRunTick = nowTick;
        runTotal++;
        return MobGoalDecision.RUN;
    }

    /**
     * Register (or re-register on band change) the mob's throttle
     * period. Re-registering recomputes the phase from the entity key,
     * so it is only done when the band actually changes; a mob
     * oscillating across a band edge re-phases each crossing, which is
     * harmless (the max-skip bound still applies) but visible in tests.
     */
    private void registerBand(long entityKey, MobState state, double distSq) {
        double farSq = settings.farRadiusBlocks() * settings.farRadiusBlocks();
        int period = distSq <= farSq
                ? settings.midPeriodTicks()
                : settings.farPeriodTicks();
        if (state.periodTicks != period) {
            state.periodTicks = period;
            throttle.register(entityKey, period, false);
        }
    }

    /** Drop per-mob state when the mob leaves the level. */
    public void forget(long entityKey) {
        states.remove(entityKey);
        throttle.unregister(entityKey);
    }

    /** Drop all per-mob state (server stop). Counters are kept. */
    public void clear() {
        for (Long key : states.keySet()) {
            throttle.unregister(key);
        }
        states.clear();
    }

    public int trackedMobs() {
        return states.size();
    }

    public Counters counters() {
        return new Counters(decided, runTotal, heldTotal, disabledRuns,
                exemptRuns, nearRuns, forcedRuns, periodHolds, budgetHolds,
                failOpens, throttle.evaluations(), throttle.deferrals(),
                states.size());
    }
}
