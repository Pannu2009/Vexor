package com.arzh.vexor.chronictick.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.function.LongSupplier;

/**
 * Defers units of work across ticks so one tick does not try to do
 * everything at once.
 *
 * <p>Own design notes:
 * <ul>
 *   <li>Ordering is highest effective priority first, oldest submission
 *       first on a tie (stable, no starvation by reordering).</li>
 *   <li>Waiting jobs age: every tick waited adds a small priority bonus,
 *       capped, so a steady stream of urgent work cannot starve old work
 *       forever.</li>
 *   <li>A job whose estimate does not fit the remaining budget is left
 *       queued for the next tick — unless nothing has run yet this tick
 *       (an oversized job must still make progress) or its deadline has
 *       arrived (a late job runs and the overrun is reported).</li>
 *   <li>The clock is injectable so behaviour is testable without sleeping.</li>
 * </ul>
 *
 * <p>Not thread-safe: intended to be driven from the single ticking thread.
 */
public final class TickScheduler {

    /** Handle for cancelling a queued (or recurring) job. */
    public interface Handle {
        /** @return true if this call cancelled work that had not run yet */
        boolean cancel();

        boolean isCancelled();

        boolean isDone();
    }

    /** Outcome of one {@link #runTick(long)} call. */
    public record TickStats(long tick, int ran, int deferred, int queued,
                            long spentNanos, long overrunNanos) {
    }

    private static final int MAX_AGING_BONUS = 32;

    private final LongSupplier nanoClock;
    private final int agingStepPerTick;
    private final PriorityQueue<Job> queue;
    private long nextSequence;
    private long currentTick;

    /** Scheduler using the system nano clock, aging +1 priority per tick waited. */
    public TickScheduler() {
        this(System::nanoTime, 1);
    }

    public TickScheduler(LongSupplier nanoClock, int agingStepPerTick) {
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        if (agingStepPerTick < 0) {
            throw new IllegalArgumentException("agingStepPerTick must be >= 0");
        }
        this.agingStepPerTick = agingStepPerTick;
        // Priority is re-evaluated each tick (aging/deadlines change it), so
        // the queue is drained into a sorted snapshot per tick rather than
        // trusting heap order baked in at submission time.
        this.queue = new PriorityQueue<>(Comparator.comparingLong((Job j) -> j.sequence));
    }

    public long currentTick() {
        return currentTick;
    }

    public int queuedCount() {
        int n = 0;
        for (Job job : queue) {
            if (!job.cancelled) {
                n++;
            }
        }
        return n;
    }

    /** Queues work for the next tick that runs. Higher priority runs earlier. */
    public Handle submit(int priority, long estimatedNanos, Runnable work) {
        return submitAt(priority, estimatedNanos, currentTick, work);
    }

    /**
     * Queues work that becomes eligible at {@code earliestTick} and is
     * treated as must-run once {@code deadlineTick} is reached.
     * Use {@code Long.MAX_VALUE} for no deadline.
     */
    public Handle submitAt(int priority, long estimatedNanos, long earliestTick,
                           long deadlineTick, Runnable work) {
        Objects.requireNonNull(work, "work");
        if (estimatedNanos < 0L) {
            throw new IllegalArgumentException("estimatedNanos must be >= 0");
        }
        if (deadlineTick < earliestTick) {
            throw new IllegalArgumentException("deadlineTick before earliestTick");
        }
        Job job = new Job(priority, estimatedNanos, earliestTick, deadlineTick, 0L, work);
        queue.add(job);
        return job;
    }

    public Handle submitAt(int priority, long estimatedNanos, long earliestTick, Runnable work) {
        return submitAt(priority, estimatedNanos, earliestTick, Long.MAX_VALUE, work);
    }

    /**
     * Queues work repeating every {@code periodTicks} ticks, first run after
     * {@code initialDelayTicks}. Cancelling the handle stops future runs.
     * A recurring job that falls behind runs once, not once per missed
     * period — catching up in a burst would defeat the budget.
     */
    public Handle submitRecurring(int priority, long estimatedNanos,
                                  long initialDelayTicks, long periodTicks, Runnable work) {
        Objects.requireNonNull(work, "work");
        if (estimatedNanos < 0L || initialDelayTicks < 0L || periodTicks <= 0L) {
            throw new IllegalArgumentException("bad estimate/delay/period");
        }
        Job job = new Job(priority, estimatedNanos,
                currentTick + initialDelayTicks, Long.MAX_VALUE, periodTicks, work);
        queue.add(job);
        return job;
    }

    /**
     * Runs eligible work until the budget is spent, then advances the tick.
     *
     * @param budgetNanos time allowance for this tick
     * @return what ran, what was deferred, and any overrun
     */
    public TickStats runTick(long budgetNanos) {
        TickBudget budget = new TickBudget(budgetNanos);
        long tick = currentTick;

        List<Job> eligible = new ArrayList<>();
        List<Job> waiting = new ArrayList<>();
        for (Job job : queue) {
            if (job.cancelled) {
                job.done = true;
            } else if (job.earliestTick <= tick) {
                eligible.add(job);
            } else {
                waiting.add(job);
            }
        }
        queue.clear();
        queue.addAll(waiting);

        eligible.sort(Comparator
                .comparingInt((Job j) -> effectivePriority(j, tick)).reversed()
                .thenComparingLong(j -> j.sequence));

        int ran = 0;
        int deferred = 0;
        for (Job job : eligible) {
            if (job.cancelled) {
                job.done = true;
                continue;
            }
            boolean mustRun = tick >= job.deadlineTick;
            if (!mustRun && ran > 0 && !budget.fits(job.estimatedNanos)) {
                queue.add(job);
                deferred++;
                continue;
            }
            long start = nanoClock.getAsLong();
            try {
                job.work.run();
            } finally {
                budget.charge(nanoClock.getAsLong() - start);
            }
            ran++;
            if (job.periodTicks > 0L && !job.cancelled) {
                job.earliestTick = tick + job.periodTicks;
                job.submittedTick = tick;
                job.sequence = nextSequence++;
                queue.add(job);
            } else {
                job.done = true;
            }
        }

        currentTick = tick + 1L;
        return new TickStats(tick, ran, deferred, queuedCount(),
                budget.spentNanos(), budget.overrunNanos());
    }

    private int effectivePriority(Job job, long tick) {
        long waited = Math.max(0L, tick - job.submittedTick);
        long bonus = Math.min(MAX_AGING_BONUS, waited * agingStepPerTick);
        long overdueBoost = tick >= job.deadlineTick ? MAX_AGING_BONUS + 1L : 0L;
        long value = (long) job.priority + bonus + overdueBoost;
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (value < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) value;
    }

    private final class Job implements Handle {
        private final int priority;
        private final long estimatedNanos;
        private final long deadlineTick;
        private final long periodTicks;
        private final Runnable work;
        private long earliestTick;
        private long submittedTick;
        private long sequence;
        private boolean cancelled;
        private boolean done;

        Job(int priority, long estimatedNanos, long earliestTick,
            long deadlineTick, long periodTicks, Runnable work) {
            this.priority = priority;
            this.estimatedNanos = estimatedNanos;
            this.earliestTick = earliestTick;
            this.deadlineTick = deadlineTick;
            this.periodTicks = periodTicks;
            this.work = work;
            this.submittedTick = currentTick;
            this.sequence = nextSequence++;
        }

        @Override
        public boolean cancel() {
            if (cancelled || done) {
                return false;
            }
            cancelled = true;
            return true;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public boolean isDone() {
            return done;
        }
    }
}
