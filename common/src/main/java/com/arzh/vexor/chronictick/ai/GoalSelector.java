package com.arzh.vexor.chronictick.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Priority goal selector with mutex groups, preemption, per-goal cooldowns
 * and throttled condition polling.
 *
 * <p>Per {@link #tick(long)} the selector, in order:
 * <ol>
 *   <li>stops running goals that are disabled or whose
 *       {@link TickGoal#canContinue} now returns false;</li>
 *   <li>polls idle goals (most important first, honouring each goal's check
 *       interval and cooldown) and starts those that want to run, preempting
 *       strictly lower-priority interruptible goals that share a mutex bit;</li>
 *   <li>ticks every running goal in ascending priority order.</li>
 * </ol>
 *
 * <p>Invariants: no two running goals share a mutex bit; a goal never starts
 * during its cooldown; equal priority never preempts. Tick values must be
 * non-decreasing. Not thread-safe: confine one selector to one entity/tick
 * thread, which is the normal arrangement.
 */
public final class GoalSelector {

    /** Selector-wide limits. {@code maxStartsPerTick <= 0} means unlimited. */
    public record Config(int maxStartsPerTick) {
        public static Config defaults() {
            return new Config(0);
        }
    }

    /** Cumulative counters since construction, for profiling and tests. */
    public record Stats(long starts, long finishes, long preemptions,
                        long startPolls, long pollsSkippedByThrottle) {
    }

    private static final class Entry {
        final TickGoal goal;
        final int registrationOrder;
        boolean enabled = true;
        boolean running;
        long cooldownUntil = Long.MIN_VALUE;
        long nextPollTick = Long.MIN_VALUE;

        Entry(TickGoal goal, int registrationOrder) {
            this.goal = goal;
            this.registrationOrder = registrationOrder;
        }
    }

    private final Config config;
    private final Map<String, Entry> byName = new LinkedHashMap<>();
    private List<Entry> sorted = List.of();
    private int nextRegistrationOrder;
    private boolean selectorEnabled = true;
    private boolean ticking;
    private long lastTick = Long.MIN_VALUE;

    private long starts;
    private long finishes;
    private long preemptions;
    private long startPolls;
    private long pollsSkippedByThrottle;

    public GoalSelector() {
        this(Config.defaults());
    }

    public GoalSelector(Config config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    // ------------------------------------------------------------------ setup

    /** Registers a goal. Names must be unique within this selector. */
    public void register(TickGoal goal) {
        Objects.requireNonNull(goal, "goal");
        requireNotTicking("register");
        String name = Objects.requireNonNull(goal.name(), "goal name");
        if (goal.checkIntervalTicks() < 1L) {
            throw new IllegalArgumentException(name + ": checkIntervalTicks must be >= 1");
        }
        if (goal.cooldownTicks() < 0L) {
            throw new IllegalArgumentException(name + ": cooldownTicks must be >= 0");
        }
        if (byName.putIfAbsent(name, new Entry(goal, nextRegistrationOrder)) != null) {
            throw new IllegalArgumentException("duplicate goal name: " + name);
        }
        nextRegistrationOrder++;
        resort();
    }

    /** Removes a goal, stopping it first if it is running. Returns false if absent. */
    public boolean remove(String name, long tick) {
        requireNotTicking("remove");
        Entry entry = byName.remove(name);
        if (entry == null) {
            return false;
        }
        if (entry.running) {
            stopEntry(entry, tick, TickGoal.StopReason.REMOVED);
        }
        resort();
        return true;
    }

    /** Enables/disables one goal. Disabling a running goal stops it next tick. */
    public void setGoalEnabled(String name, boolean enabled) {
        Entry entry = byName.get(name);
        if (entry == null) {
            throw new IllegalArgumentException("unknown goal: " + name);
        }
        entry.enabled = enabled;
    }

    /** Master switch. While disabled, running goals are stopped and none start. */
    public void setEnabled(boolean enabled) {
        this.selectorEnabled = enabled;
    }

    public boolean isEnabled() {
        return selectorEnabled;
    }

    // ---------------------------------------------------------------- queries

    public boolean isRunning(String name) {
        Entry entry = byName.get(name);
        return entry != null && entry.running;
    }

    /** Names of running goals, most important first. */
    public List<String> runningGoals() {
        List<String> names = new ArrayList<>();
        for (Entry entry : sorted) {
            if (entry.running) {
                names.add(entry.goal.name());
            }
        }
        return List.copyOf(names);
    }

    /** Ticks until the named goal may start again (0 if it may start now). */
    public long cooldownRemaining(String name, long tick) {
        Entry entry = byName.get(name);
        if (entry == null) {
            throw new IllegalArgumentException("unknown goal: " + name);
        }
        return Math.max(0L, entry.cooldownUntil - tick);
    }

    public int goalCount() {
        return byName.size();
    }

    public Stats stats() {
        return new Stats(starts, finishes, preemptions, startPolls, pollsSkippedByThrottle);
    }

    // ------------------------------------------------------------------- tick

    public void tick(long tick) {
        if (ticking) {
            throw new IllegalStateException("re-entrant GoalSelector.tick");
        }
        if (tick < lastTick) {
            throw new IllegalArgumentException("tick went backwards: " + lastTick + " -> " + tick);
        }
        lastTick = tick;
        ticking = true;
        try {
            retireFinishedGoals(tick);
            if (selectorEnabled) {
                startEligibleGoals(tick);
            }
            for (Entry entry : sorted) {
                if (entry.running) {
                    entry.goal.tick(tick);
                }
            }
        } finally {
            ticking = false;
        }
    }

    /** Stops every running goal (for example when the entity is removed). */
    public void stopAll(long tick, TickGoal.StopReason reason) {
        requireNotTicking("stopAll");
        for (Entry entry : sorted) {
            if (entry.running) {
                stopEntry(entry, tick, reason);
            }
        }
    }

    // --------------------------------------------------------------- internals

    private void retireFinishedGoals(long tick) {
        for (Entry entry : sorted) {
            if (!entry.running) {
                continue;
            }
            if (!selectorEnabled || !entry.enabled) {
                stopEntry(entry, tick, TickGoal.StopReason.DISABLED);
            } else if (tick >= entry.nextPollTick) {
                entry.nextPollTick = tick + entry.goal.checkIntervalTicks();
                if (!entry.goal.canContinue(tick)) {
                    finishes++;
                    stopEntry(entry, tick, TickGoal.StopReason.FINISHED);
                }
            }
        }
    }

    private void startEligibleGoals(long tick) {
        int startedThisTick = 0;
        for (Entry candidate : sorted) {
            if (config.maxStartsPerTick() > 0 && startedThisTick >= config.maxStartsPerTick()) {
                break;
            }
            if (candidate.running || !candidate.enabled || tick < candidate.cooldownUntil) {
                continue;
            }
            if (tick < candidate.nextPollTick) {
                pollsSkippedByThrottle++;
                continue;
            }
            // A candidate blocked by a non-preemptible conflict is not polled
            // at all: its condition test may be the expensive part.
            List<Entry> conflicts = conflictsOf(candidate);
            if (!allPreemptibleBy(candidate, conflicts)) {
                continue;
            }
            candidate.nextPollTick = tick + candidate.goal.checkIntervalTicks();
            startPolls++;
            if (!candidate.goal.canStart(tick)) {
                continue;
            }
            for (Entry conflict : conflicts) {
                preemptions++;
                stopEntry(conflict, tick, TickGoal.StopReason.INTERRUPTED);
            }
            candidate.running = true;
            candidate.nextPollTick = tick + candidate.goal.checkIntervalTicks();
            starts++;
            startedThisTick++;
            candidate.goal.start(tick);
        }
    }

    private List<Entry> conflictsOf(Entry candidate) {
        int mask = candidate.goal.mutexMask();
        if (mask == 0) {
            return List.of();
        }
        List<Entry> conflicts = new ArrayList<>();
        for (Entry other : sorted) {
            if (other != candidate && other.running && (other.goal.mutexMask() & mask) != 0) {
                conflicts.add(other);
            }
        }
        return conflicts;
    }

    private static boolean allPreemptibleBy(Entry candidate, List<Entry> conflicts) {
        for (Entry conflict : conflicts) {
            boolean strictlyLessImportant = conflict.goal.priority() > candidate.goal.priority();
            if (!strictlyLessImportant || !conflict.goal.interruptible()) {
                return false;
            }
        }
        return true;
    }

    private void stopEntry(Entry entry, long tick, TickGoal.StopReason reason) {
        entry.running = false;
        long cooldown = entry.goal.cooldownTicks();
        if (reason == TickGoal.StopReason.INTERRUPTED) {
            cooldown = (cooldown + 1L) / 2L; // half, rounded up: resume sooner
        }
        entry.cooldownUntil = tick + cooldown;
        // Poll again as soon as the cooldown lapses, not on the old schedule.
        entry.nextPollTick = Math.min(entry.nextPollTick, entry.cooldownUntil);
        entry.goal.stop(tick, reason);
    }

    private void resort() {
        List<Entry> entries = new ArrayList<>(byName.values());
        entries.sort(Comparator
                .comparingInt((Entry e) -> e.goal.priority())
                .thenComparingInt(e -> e.registrationOrder));
        sorted = entries;
    }

    private void requireNotTicking(String operation) {
        if (ticking) {
            throw new IllegalStateException(operation + " during GoalSelector.tick is not allowed");
        }
    }
}
