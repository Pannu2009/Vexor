package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Deficit-round-robin scheduler for recurring goal/task work. A tick has a
 * work budget; each task run costs units. Deferring work changes timing, so
 * the default budget is unbounded (everything runs, vanilla-like) and a
 * finite budget is an explicit caller opt-in. Urgent tasks bypass budget.
 * DRR gives each task a long-run share proportional to its weight, so no
 * task starves under a finite budget.
 */
public final class GoalScheduler {
    public interface Task {
        /** Work units one run costs; must be positive. */
        int cost();
        void run();
    }

    private static final class Entry {
        final Task task;
        final int weight;
        final boolean urgent;
        long deficit;
        long runs;

        Entry(Task task, int weight, boolean urgent) {
            this.task = task; this.weight = weight; this.urgent = urgent;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final LogicGate gate = new LogicGate(true);
    private int cursor;

    public LogicGate gate() { return gate; }

    public void register(Task task, int weight, boolean urgent) {
        Objects.requireNonNull(task, "task");
        if (weight <= 0) throw new IllegalArgumentException("weight must be positive");
        if (task.cost() <= 0) throw new IllegalArgumentException("cost must be positive");
        entries.add(new Entry(task, weight, urgent));
    }

    public int taskCount() { return entries.size(); }

    public long runsOf(int index) { return entries.get(index).runs; }

    /**
     * Runs tasks within {@code budgetUnits} (Long.MAX_VALUE = unbounded).
     * Returns units spent on non-urgent work. Never throws: a failing task
     * is counted and skipped, the rest still run (fail-open).
     */
    public long tick(long budgetUnits) {
        long spent = 0;
        if (!gate.isEnabled() || budgetUnits == Long.MAX_VALUE) {
            for (Entry e : entries) runOne(e);
            return spent;
        }
        // Urgent first, outside budget.
        for (Entry e : entries) if (e.urgent) runOne(e);
        if (entries.isEmpty()) return spent;
        // DRR rounds until budget exhausted or a full round runs nothing.
        boolean progressed = true;
        while (spent < budgetUnits && progressed) {
            progressed = false;
            for (int i = 0; i < entries.size() && spent < budgetUnits; i++) {
                Entry e = entries.get((cursor + i) % entries.size());
                if (e.urgent) continue;
                e.deficit += (long) e.weight * e.task.cost();
                while (e.deficit >= e.task.cost() && spent + e.task.cost() <= budgetUnits) {
                    e.deficit -= e.task.cost();
                    spent += e.task.cost();
                    runOne(e);
                    progressed = true;
                }
                if (e.deficit > (long) e.weight * e.task.cost()) {
                    e.deficit = (long) e.weight * e.task.cost(); // cap hoarding
                }
            }
            cursor = (cursor + 1) % Math.max(1, entries.size());
        }
        return spent;
    }

    private void runOne(Entry e) {
        try {
            e.task.run();
            e.runs++;
            gate.counters().countAllowed();
        } catch (RuntimeException ex) {
            gate.counters().countError();
        }
    }
}
