package com.arzh.vexor.startup;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lifecycle wiring over {@link StartupPlanner} + {@link DeferredInit}:
 * subsystems register optional, non-critical init work once; the host
 * calls {@link #onPhase} at mod-lifecycle points (client setup, then
 * per-tick slices) with a millisecond budget, and the coordinator plans
 * which waiting tasks fit that budget, hands them to the deferred
 * queue, and drains the queue inside the same budget. Tasks that do
 * not fit stay waiting and are re-planned at the next phase call, so a
 * small per-tick budget still makes progress without a long stall.
 *
 * <p>Contract for registrants: only work the game can run correctly
 * without may be registered here. A task may run late, or never (gate
 * off, dependency failed, cycle). Anything correctness-required must
 * run eagerly outside this coordinator, and consumers of a deferred
 * result must check {@link #isDone(String)} and fall back when false.
 * That is the fail-open rule: deferral is an optimisation, never a
 * precondition.
 *
 * <p>Dependency handling differs from handing everything straight to
 * {@link DeferredInit}: a task is only handed over once every
 * dependency is either already DONE or scheduled in the same batch.
 * The queue marks a task SKIPPED when a dependency is missing at drain
 * time, so handing over a task whose dependency was merely deferred
 * by budget would wrongly skip it forever. Waiting tasks whose
 * dependency FAILED or was SKIPPED are pruned here instead, counted,
 * and reported as SKIPPED via {@link #stateOf(String)}.
 *
 * <p>Nothing throws into the caller: bad registrations (null/blank
 * id, null body, duplicate id, self-dependency) are rejected with a
 * {@code false} return and a counter. Task bodies already cannot
 * throw out of the queue. A running task cannot be preempted, so the
 * budget is only as honest as the caller's cost estimate; one task
 * that runs long will overrun its slice (measured in diagnostics).
 *
 * <p>Threading: call from one thread (the client main thread in the
 * host hook). Methods are synchronized for safe publication, but the
 * underlying queue is not safe against concurrent drains, so
 * concurrent {@code onPhase} calls are not supported. A task body
 * that re-enters {@code onPhase} is refused and counted.
 */
public final class StartupCoordinator {

    /** Lifecycle points the host hook drives. Order is informational. */
    public enum Phase { CLIENT_SETUP, TICK }

    private record Spec(String id, int priority, long costMs, int sequence,
                        Runnable body, List<String> deps) { }

    /** Point-in-time diagnostics; all counts are exact, not sampled. */
    public record Diagnostics(
            boolean enabled,
            long registered, long rejected, long prunedBlocked,
            long waiting, long queuedPending,
            long done, long failed, long skipped,
            long plansRun, long scheduledTotal, long deferredTotal,
            long drainCalls, long drainNanosTotal, long reentrantRefused,
            Phase lastPhase, long lastScheduledCostMs) { }

    private final DeferredInit queue = new DeferredInit();
    private final Map<String, Spec> waiting = new LinkedHashMap<>();
    private final Set<String> knownIds = new HashSet<>();
    private final Set<String> prunedIds = new HashSet<>();
    private int nextSequence;
    private volatile boolean enabled = true;
    private boolean draining;

    private final AtomicLong registered = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong prunedBlocked = new AtomicLong();
    private final AtomicLong plansRun = new AtomicLong();
    private final AtomicLong scheduledTotal = new AtomicLong();
    private final AtomicLong deferredTotal = new AtomicLong();
    private final AtomicLong drainCalls = new AtomicLong();
    private final AtomicLong drainNanosTotal = new AtomicLong();
    private final AtomicLong reentrantRefused = new AtomicLong();
    private volatile Phase lastPhase;
    private volatile long lastScheduledCostMs;

    /**
     * Register optional init work. {@code costMs} is the caller's
     * estimate in milliseconds (floored at 1 by the planner);
     * {@code priority} higher runs sooner. Dependencies may name tasks
     * not yet registered; such a task simply waits. Returns false,
     * never throws, on a rejected registration.
     */
    public synchronized boolean register(String id, int priority, long costMs,
                                         Runnable body, String... dependencies) {
        if (id == null || id.isBlank() || body == null || knownIds.contains(id)) {
            rejected.incrementAndGet();
            return false;
        }
        List<String> deps = new ArrayList<>();
        if (dependencies != null) {
            for (String dep : dependencies) {
                if (dep == null || dep.isBlank() || dep.equals(id)) {
                    rejected.incrementAndGet();
                    return false;
                }
                if (!deps.contains(dep)) {
                    deps.add(dep);
                }
            }
        }
        waiting.put(id, new Spec(id, priority, costMs, nextSequence++, body,
                List.copyOf(deps)));
        knownIds.add(id);
        registered.incrementAndGet();
        return true;
    }

    /** Master gate. Off: phases run nothing; waiting work is retained. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        queue.setEnabled(enabled);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public synchronized boolean hasPending() {
        return !waiting.isEmpty() || queue.pendingCount() > 0;
    }

    /** DONE check for consumers; false for unknown/waiting/failed ids. */
    public boolean isDone(String id) {
        return stateOf(id) == DeferredInit.TaskState.DONE;
    }

    /** State of a task, or null if the id was never registered. */
    public synchronized DeferredInit.TaskState stateOf(String id) {
        if (id == null) {
            return null;
        }
        if (waiting.containsKey(id)) {
            return DeferredInit.TaskState.PENDING;
        }
        if (prunedIds.contains(id)) {
            return DeferredInit.TaskState.SKIPPED;
        }
        return queue.stateOf(id);
    }

    /**
     * Plan + drain one lifecycle slice. {@code budgetMs} bounds both
     * the planner's scheduled cost and the queue drain time; values
     * below 1 are clamped to 1 so a phase always makes progress.
     * Returns how many tasks ran in this call. Never throws.
     */
    public synchronized int onPhase(Phase phase, long budgetMs) {
        if (!enabled || phase == null) {
            return 0;
        }
        if (draining) {
            reentrantRefused.incrementAndGet();
            return 0;
        }
        long budget = Math.max(1L, budgetMs);
        lastPhase = phase;
        pruneBlockedLocked();
        scheduleLocked(budget);
        draining = true;
        long started = System.nanoTime();
        int ran;
        try {
            ran = queue.drain(budget * 1_000_000L);
        } finally {
            draining = false;
            drainCalls.incrementAndGet();
            drainNanosTotal.addAndGet(System.nanoTime() - started);
        }
        // A failure in this drain may block waiting dependents.
        pruneBlockedLocked();
        return ran;
    }

    private void scheduleLocked(long budgetMs) {
        if (waiting.isEmpty()) {
            lastScheduledCostMs = 0;
            return;
        }
        // The planner is dependency-blind, so plan, then check: a
        // scheduled task whose dependency is neither DONE nor in this
        // batch must wait, or the queue would skip it for a missing
        // dependency. Excluding it frees budget its dependency may
        // need, so re-plan without the violators until the scheduled
        // set is dependency-closed. Each round excludes at least one
        // task, so this terminates.
        Set<String> excluded = new HashSet<>();
        StartupPlanner.Plan plan;
        Set<String> scheduledIds;
        while (true) {
            List<StartupPlanner.PlannedTask> candidates = new ArrayList<>();
            for (Spec spec : waiting.values()) {
                if (!excluded.contains(spec.id())) {
                    candidates.add(new StartupPlanner.PlannedTask(
                            spec.id(), spec.priority(), spec.costMs(),
                            spec.sequence()));
                }
            }
            plan = StartupPlanner.plan(candidates, new StartupBudget(budgetMs));
            plansRun.incrementAndGet();
            scheduledIds = new HashSet<>();
            for (StartupPlanner.PlannedTask task : plan.scheduled()) {
                scheduledIds.add(task.id());
            }
            Set<String> violators = new HashSet<>();
            for (String id : scheduledIds) {
                for (String dep : waiting.get(id).deps()) {
                    if (!scheduledIds.contains(dep)
                            && queue.stateOf(dep) != DeferredInit.TaskState.DONE) {
                        violators.add(id);
                        break;
                    }
                }
            }
            if (violators.isEmpty()) {
                // Dependency-closed can still contain a cycle. Keep
                // cycle members (and their dependents) waiting here
                // instead of handing them to the queue, where they
                // would sit pending with no way to report why.
                Set<String> resolvable = new HashSet<>();
                boolean grew = true;
                while (grew) {
                    grew = false;
                    for (String id : scheduledIds) {
                        if (resolvable.contains(id)) {
                            continue;
                        }
                        boolean ready = true;
                        for (String dep : waiting.get(id).deps()) {
                            if (!resolvable.contains(dep)
                                    && queue.stateOf(dep)
                                            != DeferredInit.TaskState.DONE) {
                                ready = false;
                                break;
                            }
                        }
                        if (ready) {
                            resolvable.add(id);
                            grew = true;
                        }
                    }
                }
                violators.addAll(scheduledIds);
                violators.removeAll(resolvable);
            }
            if (violators.isEmpty()) {
                break;
            }
            excluded.addAll(violators);
        }

        long scheduledCost = 0;
        for (StartupPlanner.PlannedTask task : plan.scheduled()) {
            if (!scheduledIds.contains(task.id())) {
                continue;
            }
            Spec spec = waiting.remove(task.id());
            queue.register(spec.id(), spec.body(),
                    spec.deps().toArray(new String[0]));
            scheduledCost += task.costUnits();
            scheduledTotal.incrementAndGet();
        }
        deferredTotal.addAndGet(waiting.size());
        lastScheduledCostMs = scheduledCost;
    }

    private void pruneBlockedLocked() {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Spec spec : new ArrayList<>(waiting.values())) {
                for (String dep : spec.deps()) {
                    DeferredInit.TaskState depState = stateOf(dep);
                    if (depState == DeferredInit.TaskState.FAILED
                            || depState == DeferredInit.TaskState.SKIPPED) {
                        waiting.remove(spec.id());
                        prunedIds.add(spec.id());
                        prunedBlocked.incrementAndGet();
                        changed = true;
                        break;
                    }
                }
            }
        }
    }

    public synchronized Diagnostics diagnostics() {
        return new Diagnostics(
                enabled,
                registered.get(), rejected.get(), prunedBlocked.get(),
                waiting.size(), queue.pendingCount(),
                queue.doneCount(), queue.failedCount(),
                queue.skippedCount() + prunedBlocked.get(),
                plansRun.get(), scheduledTotal.get(), deferredTotal.get(),
                drainCalls.get(), drainNanosTotal.get(),
                reentrantRefused.get(),
                lastPhase, lastScheduledCostMs);
    }
}
