package com.arzh.vexor.logic;

import java.util.HashMap;
import java.util.Map;

/**
 * Spreads periodic AI task evaluations across ticks. OPT-IN, default OFF:
 * while disabled every task is due every tick (vanilla-identical).
 * Each task has a period and a phase offset derived from its id hash so
 * tasks do not synchronise onto the same tick. A per-tick budget caps
 * evaluations; overflow defers, never drops. Exempt tasks always run.
 */
public final class TaskThrottle {
    private record Task(int periodTicks, int phase, boolean exempt) {}

    private final Map<Long, Task> tasks = new HashMap<>();
    private final int budgetPerTick;
    private boolean enabled = false; // opt-in: gameplay-affecting
    private long currentTick = -1;
    private int usedThisTick;
    private long evaluations, deferrals, exemptRuns;

    /** Budget derived: 256 evaluations/tick bounds AI scan cost while
     *  still cycling 256*period tasks; callers may tune. */
    public TaskThrottle() { this(256); }

    public TaskThrottle(int budgetPerTick) {
        if (budgetPerTick < 1) throw new IllegalArgumentException("budget must be >= 1");
        this.budgetPerTick = budgetPerTick;
    }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isEnabled() { return enabled; }

    public void register(long taskId, int periodTicks, boolean exempt) {
        if (periodTicks < 1) throw new IllegalArgumentException("period must be >= 1");
        int phase = periodTicks == 1 ? 0 : Math.floorMod(Long.hashCode(taskId * 0x9E3779B97F4A7C15L), periodTicks);
        tasks.put(taskId, new Task(periodTicks, phase, exempt));
    }

    public void unregister(long taskId) { tasks.remove(taskId); }

    /** True if the task should evaluate on this tick. */
    public boolean due(long taskId, long tick) {
        if (!enabled) { evaluations++; return true; }
        Task task = tasks.get(taskId);
        if (task == null) { evaluations++; return true; } // unknown = fail-open run
        if (task.exempt()) { exemptRuns++; evaluations++; return true; }
        if (tick != currentTick) { currentTick = tick; usedThisTick = 0; }
        boolean scheduled = Math.floorMod(tick - task.phase(), task.periodTicks()) == 0;
        if (!scheduled) return false;
        if (usedThisTick >= budgetPerTick) { deferrals++; return false; }
        usedThisTick++; evaluations++;
        return true;
    }

    public long evaluations() { return evaluations; }
    public long deferrals() { return deferrals; }
    public long exemptRuns() { return exemptRuns; }
    public int registeredTasks() { return tasks.size(); }
}
