/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Bounded, deduplicating, budgeted queue for chunk-generation tasks.
 *
 * <p><b>Queue-bound invariant:</b> {@code size() <= capacity()} and
 * {@code inFlightSize() <= maxInFlight()} hold at the exit of every public
 * method, on every path. There is no path that inserts first and trims
 * later: a duplicate never adds an entry, an evicting offer removes its
 * victim before inserting, a shrink evicts down to the new bound before
 * returning, and draining stops when the in-flight lease table is full.
 * {@link Stats} exposes {@code maxObservedSize} so the bound can be audited
 * after the fact, not merely observed in the present.
 *
 * <p><b>In-flight leases (dedup does not end at drain):</b> a drained task
 * moves into a bounded in-flight table and its key stays deduplicated until
 * the executor calls {@link #complete(ChunkKey)} — after execution, after a
 * failure it will not retry through this lease, or after deciding at the
 * pre-execution wanted-check not to run it at all. Re-offering an in-flight
 * key returns {@link OfferResult#DUPLICATE_IN_FLIGHT} and queues nothing, so
 * the same chunk cannot be generated twice concurrently through this queue.
 * {@code cancel}/{@code cancelDimension}/{@code clear} only remove
 * <em>queued</em> work; they cannot recall a lease. That is why the executor
 * must re-check dimension liveness / wantedness immediately before starting
 * each drained task and {@code complete} the lease instead of running it if
 * the work is no longer wanted. If leases are never completed, draining
 * stops at {@code maxInFlight} — backpressure, by design, not a deadlock the
 * queue can resolve on its own. Total retained tasks are therefore bounded
 * by {@code capacity + maxInFlight} (default {@code maxInFlight} equals the
 * construction-time capacity).
 *
 * <p><b>Budget:</b> {@link #drainForTick(long)} hands out at most
 * {@code maxTasksPerTick} tasks whose estimated costs sum to at most
 * {@code maxCostPerTick} budget units, with one exception: the first task of
 * a tick is always handed out even if its cost alone exceeds the budget, so
 * an oversized task can never deadlock the queue. The in-flight cap is never
 * overridden by that exception. Cost is in abstract units supplied by the
 * caller, never wall-clock time. Drain ticks must be strictly increasing: a
 * repeat or backwards tick returns an empty list and grants no fresh budget,
 * so a double-call bug cannot double per-tick generation. A tick source
 * that resets (server restart) needs a new queue instance.
 *
 * <p><b>Ordering, aging, starvation:</b> highest effective priority first,
 * FIFO within a level. Effective priority is base priority plus one level
 * per {@code agingIntervalTicks} waited, capped at
 * {@link TaskPriority#URGENT}. The precise guarantee is: <em>admitted</em>
 * low work cannot starve — given monotonic ticks, a drain every tick, and
 * leases being completed, aging plus the FIFO tie-break plus
 * first-task-always-drains eventually surface it. Work that was
 * <em>rejected</em> ({@link OfferResult#REJECTED_FULL}) accrues no aging
 * inside the queue, because nothing about it is retained. To preserve its
 * wait, the integrator keeps the request's first-seen tick in its own
 * wanted-set (the set it already re-derives requests from — not a retry
 * list of tasks) and retries with
 * {@code offer(new WorldgenTask(key, priority, cost, firstSeenTick), now)}.
 * Admission eviction compares <em>effective</em> priorities at {@code now},
 * so a long-waiting retry can evict strictly weaker queued work; it still
 * cannot evict work of equal effective priority, and a queue saturated with
 * effective-{@code URGENT} work can keep rejecting until drains free slots.
 * That limit is stated, not hidden: there is no unqualified
 * "low work cannot starve" promise for never-admitted work.
 *
 * <p><b>Stale work:</b> the latest duplicate offer wins on priority: a
 * higher-priority duplicate upgrades in place (original enqueue tick and
 * FIFO position preserved), a lower-priority duplicate downgrades in place
 * and resets the enqueue tick to {@code now} so wait served at the higher
 * priority does not immediately re-promote it through aging. Cost always
 * follows the latest duplicate; a non-null action replaces the stored one, a
 * null action keeps it (null means "dispatch by key / no action supplied",
 * never a silent erase). Optionally, {@code maxWaitTicks > 0} expires
 * admitted work that has waited strictly longer than that at drain time:
 * expired tasks are dropped, counted in {@link Stats#expired()}, and do not
 * consume drain budget. With expiry disabled (the default), aging promotes
 * stale admitted work toward {@code URGENT} — that is the stated policy, and
 * the pre-execution wanted-check is then the stale-work defence.
 *
 * <p><b>Tick contract:</b> one tick source. Every call that needs "now"
 * takes it explicitly ({@code offer(task, now)}, {@code drainForTick(now)},
 * {@code resize(capacity, now)}); the queue keeps no "last seen tick" for a
 * stray future-dated call to poison. {@code task.enqueuedTick()} is when the
 * request was first seen, which for a fresh offer equals {@code now} (the
 * one-arg {@link #offer(WorldgenTask)} shorthand assumes exactly that) and
 * for a retry is the preserved first-seen tick. A future-dated
 * {@code enqueuedTick} simply clamps its wait at zero. Victim choice is
 * always aged at the explicit {@code now}, never at an incoming task's tick.
 *
 * <p><b>Backpressure:</b> when full, an incoming task is accepted only if
 * its effective priority at {@code now} is strictly higher than the
 * effective priority of the weakest queued task, which it evicts (newest
 * among the weakest, so older waiting work is preserved). Equal effective
 * priority never evicts. Rejected offers are reported, never silently
 * dropped into an overflow list — there is no overflow list.
 *
 * <p><b>Threading:</b> every state-bearing public method is synchronized;
 * the final-config getters ({@link #maxTasksPerTick()},
 * {@link #maxCostPerTick()}, {@link #agingIntervalTicks()},
 * {@link #maxInFlight()}, {@link #maxWaitTicks()}) read final fields and are
 * not. Task actions are never executed by the queue, and drained tasks are
 * returned for the caller to run outside the lock.
 *
 * <p><b>Complexity:</b> selection is a linear scan, O(capacity) per drained,
 * expired, or evicted task, inside the lock. Capacity and
 * {@code maxTasksPerTick} are therefore capped at {@link #MAX_CAPACITY};
 * the real lock-hold knob is {@code capacity x maxTasksPerTick} per drain
 * (defaults 512 x 8). At worldgen queue sizes this is cheaper and simpler
 * than a heap whose keys would need invalidation on every priority change
 * and aging step.
 */
public final class WorldgenTaskQueue {

    /** Hard ceiling on capacity and per-tick task count; bounds memory and scans. */
    public static final int MAX_CAPACITY = 8192;

    public static final int DEFAULT_CAPACITY = 512;
    public static final int DEFAULT_MAX_TASKS_PER_TICK = 8;
    public static final int DEFAULT_MAX_COST_PER_TICK = 64;
    public static final long DEFAULT_AGING_INTERVAL_TICKS = 100L;
    /** 0 = expiry disabled. */
    public static final long DEFAULT_MAX_WAIT_TICKS = 0L;

    /** What happened to one offer call. */
    public enum OfferResult {
        /** Inserted; queue had room. */
        ACCEPTED,
        /** Inserted after evicting the weakest queued task; see evicted key. */
        ACCEPTED_EVICTED,
        /** Key already queued at the same priority; latest cost/action applied. */
        DUPLICATE_KEPT,
        /** Key already queued lower; upgraded in place, wait preserved. */
        DUPLICATE_UPGRADED,
        /** Key already queued higher; downgraded in place, wait reset to now. */
        DUPLICATE_DOWNGRADED,
        /** Key is drained but not yet completed; nothing queued. */
        DUPLICATE_IN_FLIGHT,
        /** Queue full and incoming effective priority did not beat the weakest. */
        REJECTED_FULL
    }

    /**
     * Outcome of one offer.
     *
     * @param result     what happened
     * @param evictedKey key of the evicted task, non-null only for
     *                   {@link OfferResult#ACCEPTED_EVICTED}
     * @param sizeAfter  queued size after the offer; always {@code <= capacity()}
     */
    public record OfferOutcome(OfferResult result, ChunkKey evictedKey, int sizeAfter) {
        public boolean accepted() {
            return result == OfferResult.ACCEPTED || result == OfferResult.ACCEPTED_EVICTED;
        }
    }

    /**
     * Atomic snapshot of counters and current sizes. Identities, true at all
     * times: {@code offered == accepted + duplicates + rejectedFull};
     * {@code accepted == size + drained + evicted + cancelled + cleared +
     * expired}; {@code drained == inFlight + completed}.
     * {@code maxObservedSize} never exceeds the largest capacity ever set.
     */
    public record Stats(
            long offered,
            long accepted,
            long duplicates,
            long rejectedFull,
            long evicted,
            long cancelled,
            long cleared,
            long expired,
            long drained,
            long completed,
            int size,
            int capacity,
            int inFlight,
            int maxObservedSize) {
    }

    private record Entry(WorldgenTask task, long sequence) {
    }

    private final Map<ChunkKey, Entry> entries = new HashMap<>();
    private final Map<ChunkKey, WorldgenTask> inFlight = new HashMap<>();
    private final int maxTasksPerTick;
    private final int maxCostPerTick;
    private final long agingIntervalTicks;
    private final int maxInFlight;
    private final long maxWaitTicks;

    private int capacity;
    private long nextSequence;
    private boolean hasDrained;
    private long lastDrainTick;

    private long offered;
    private long accepted;
    private long duplicates;
    private long rejectedFull;
    private long evicted;
    private long cancelled;
    private long cleared;
    private long expired;
    private long drained;
    private long completed;
    private int maxObservedSize;

    /**
     * Full configuration.
     *
     * @param capacity           maximum queued tasks, 1..{@link #MAX_CAPACITY}
     * @param maxTasksPerTick    drain count budget, 1..{@link #MAX_CAPACITY}
     * @param maxCostPerTick     drain cost budget, at least 1
     * @param agingIntervalTicks ticks waited per +1 effective level; 0 disables
     * @param maxInFlight        maximum drained-but-not-completed leases,
     *                           1..{@link #MAX_CAPACITY}
     * @param maxWaitTicks       admitted work waiting strictly longer than
     *                           this at drain time expires; 0 disables expiry
     */
    public WorldgenTaskQueue(int capacity, int maxTasksPerTick, int maxCostPerTick,
                             long agingIntervalTicks, int maxInFlight, long maxWaitTicks) {
        this.capacity = requireCapacity(capacity);
        if (maxTasksPerTick < 1 || maxTasksPerTick > MAX_CAPACITY) {
            throw new IllegalArgumentException(
                    "maxTasksPerTick must be 1.." + MAX_CAPACITY + ": " + maxTasksPerTick);
        }
        if (maxCostPerTick < 1) {
            throw new IllegalArgumentException("maxCostPerTick must be >= 1: " + maxCostPerTick);
        }
        if (agingIntervalTicks < 0) {
            throw new IllegalArgumentException("agingIntervalTicks must be >= 0: " + agingIntervalTicks);
        }
        if (maxInFlight < 1 || maxInFlight > MAX_CAPACITY) {
            throw new IllegalArgumentException(
                    "maxInFlight must be 1.." + MAX_CAPACITY + ": " + maxInFlight);
        }
        if (maxWaitTicks < 0) {
            throw new IllegalArgumentException("maxWaitTicks must be >= 0: " + maxWaitTicks);
        }
        this.maxTasksPerTick = maxTasksPerTick;
        this.maxCostPerTick = maxCostPerTick;
        this.agingIntervalTicks = agingIntervalTicks;
        this.maxInFlight = maxInFlight;
        this.maxWaitTicks = maxWaitTicks;
    }

    /** No expiry; in-flight cap defaults to the construction-time capacity. */
    public WorldgenTaskQueue(int capacity, int maxTasksPerTick, int maxCostPerTick,
                             long agingIntervalTicks) {
        this(capacity, maxTasksPerTick, maxCostPerTick, agingIntervalTicks,
                capacity, DEFAULT_MAX_WAIT_TICKS);
    }

    /** Queue with default budgets and aging; only the bound is chosen by the caller. */
    public WorldgenTaskQueue(int capacity) {
        this(capacity, DEFAULT_MAX_TASKS_PER_TICK, DEFAULT_MAX_COST_PER_TICK,
                DEFAULT_AGING_INTERVAL_TICKS);
    }

    public WorldgenTaskQueue() {
        this(DEFAULT_CAPACITY);
    }

    private static int requireCapacity(int capacity) {
        if (capacity < 1 || capacity > MAX_CAPACITY) {
            throw new IllegalArgumentException(
                    "capacity must be 1.." + MAX_CAPACITY + ": " + capacity);
        }
        return capacity;
    }

    /**
     * Offers a fresh task whose {@code enqueuedTick} is the current tick.
     * Retries of a rejected request must use {@link #offer(WorldgenTask, long)}
     * with the preserved first-seen tick in the task and the real current
     * tick as {@code currentTick}.
     */
    public OfferOutcome offer(WorldgenTask task) {
        Objects.requireNonNull(task, "task");
        return offer(task, task.enqueuedTick());
    }

    /**
     * Offers one task as of {@code currentTick}. Never grows the queue past
     * capacity; see class doc for duplicate, in-flight, eviction, and
     * rejection rules.
     */
    public synchronized OfferOutcome offer(WorldgenTask task, long currentTick) {
        Objects.requireNonNull(task, "task");
        offered++;

        if (inFlight.containsKey(task.key())) {
            duplicates++;
            return new OfferOutcome(OfferResult.DUPLICATE_IN_FLIGHT, null, entries.size());
        }

        Entry existing = entries.get(task.key());
        if (existing != null) {
            duplicates++;
            int incoming = task.priority().ordinal();
            int queued = existing.task().priority().ordinal();
            // Latest priority/cost win; a null action never erases a stored one.
            Runnable action = task.action() != null ? task.action() : existing.task().action();
            if (incoming > queued) {
                // Upgrade: keep original enqueue tick and sequence so the
                // wait already served still counts toward aging/FIFO.
                WorldgenTask upgraded = new WorldgenTask(task.key(), task.priority(),
                        task.estimatedCost(), existing.task().enqueuedTick(), action);
                entries.put(task.key(), new Entry(upgraded, existing.sequence()));
                return new OfferOutcome(OfferResult.DUPLICATE_UPGRADED, null, entries.size());
            }
            if (incoming < queued) {
                // Downgrade: reset the enqueue tick to now so aging does not
                // immediately re-promote work the caller just deprioritised.
                WorldgenTask downgraded = new WorldgenTask(task.key(), task.priority(),
                        task.estimatedCost(), currentTick, action);
                entries.put(task.key(), new Entry(downgraded, existing.sequence()));
                return new OfferOutcome(OfferResult.DUPLICATE_DOWNGRADED, null, entries.size());
            }
            WorldgenTask refreshed = new WorldgenTask(task.key(), task.priority(),
                    task.estimatedCost(), existing.task().enqueuedTick(), action);
            entries.put(task.key(), new Entry(refreshed, existing.sequence()));
            return new OfferOutcome(OfferResult.DUPLICATE_KEPT, null, entries.size());
        }

        if (entries.size() < capacity) {
            insert(task);
            return new OfferOutcome(OfferResult.ACCEPTED, null, entries.size());
        }

        Entry victim = weakest(currentTick);
        if (victim != null
                && effectivePriority(task, currentTick)
                        > effectivePriority(victim.task(), currentTick)) {
            entries.remove(victim.task().key());
            evicted++;
            insert(task);
            return new OfferOutcome(OfferResult.ACCEPTED_EVICTED, victim.task().key(), entries.size());
        }

        rejectedFull++;
        return new OfferOutcome(OfferResult.REJECTED_FULL, null, entries.size());
    }

    private void insert(WorldgenTask task) {
        entries.put(task.key(), new Entry(task, nextSequence++));
        accepted++;
        maxObservedSize = Math.max(maxObservedSize, entries.size());
    }

    /**
     * Removes and returns the tasks to run this tick, best first, within the
     * count and cost budgets and the in-flight cap. Returned tasks hold
     * in-flight leases: their keys stay deduplicated until
     * {@link #complete(ChunkKey)}. The first task is always returned if the
     * queue is non-empty and a lease slot is free, even if its cost exceeds
     * the cost budget. Expired tasks (see {@code maxWaitTicks}) are dropped
     * instead of returned and consume no budget. A repeat or backwards
     * {@code currentTick} returns an empty list and grants no fresh budget.
     * The returned list is unmodifiable; run the tasks outside this queue's
     * lock, after re-checking each is still wanted.
     */
    public synchronized List<WorldgenTask> drainForTick(long currentTick) {
        if (hasDrained && currentTick <= lastDrainTick) {
            return List.of();
        }
        hasDrained = true;
        lastDrainTick = currentTick;

        if (maxWaitTicks > 0) {
            int before = entries.size();
            entries.values().removeIf(entry -> isExpired(entry.task(), currentTick));
            expired += before - entries.size();
        }

        List<WorldgenTask> batch = new ArrayList<>();
        long costUsed = 0;
        while (batch.size() < maxTasksPerTick && !entries.isEmpty()
                && inFlight.size() < maxInFlight) {
            Entry best = strongest(currentTick);
            int cost = best.task().estimatedCost();
            if (!batch.isEmpty() && costUsed + cost > maxCostPerTick) {
                break;
            }
            entries.remove(best.task().key());
            inFlight.put(best.task().key(), best.task());
            batch.add(best.task());
            costUsed += cost;
            drained++;
        }
        return List.copyOf(batch);
    }

    /**
     * Releases the in-flight lease for {@code key}. Call exactly once per
     * drained task: after execution, after a failure, or after the
     * wanted-check decides not to run it. Only then can the key be offered
     * again (e.g. a failure retry, through the normal bounded offer path).
     * Returns whether a lease was held.
     */
    public synchronized boolean complete(ChunkKey key) {
        Objects.requireNonNull(key, "key");
        if (inFlight.remove(key) != null) {
            completed++;
            return true;
        }
        return false;
    }

    /** Whether {@code key} is drained but not yet completed. */
    public synchronized boolean isInFlight(ChunkKey key) {
        Objects.requireNonNull(key, "key");
        return inFlight.containsKey(key);
    }

    public synchronized int inFlightSize() {
        return inFlight.size();
    }

    /**
     * Removes the queued task for {@code key} if present. Cannot recall an
     * in-flight lease; see {@link #complete(ChunkKey)}. Returns whether a
     * queued task was removed.
     */
    public synchronized boolean cancel(ChunkKey key) {
        Objects.requireNonNull(key, "key");
        if (entries.remove(key) != null) {
            cancelled++;
            return true;
        }
        return false;
    }

    /**
     * Removes every queued task for one dimension. In-flight leases for the
     * dimension are not recalled: the executor's wanted-check must skip and
     * complete them. Returns how many queued tasks were removed.
     */
    public synchronized int cancelDimension(String dimension) {
        Objects.requireNonNull(dimension, "dimension");
        if (dimension.isBlank()) {
            throw new IllegalArgumentException("dimension must not be blank");
        }
        int before = entries.size();
        entries.keySet().removeIf(key -> key.dimension().equals(dimension));
        int removed = before - entries.size();
        cancelled += removed;
        return removed;
    }

    /** Removes every queued task. In-flight leases are unaffected. */
    public synchronized int clear() {
        int removed = entries.size();
        entries.clear();
        cleared += removed;
        return removed;
    }

    /**
     * Changes the queued bound as of {@code currentTick}. Shrinking evicts
     * weakest tasks (aged at {@code currentTick}, newest among the weakest
     * first) until the queue fits, before returning, so the bound holds at
     * exit. In-flight leases and {@code maxInFlight} are unaffected. Returns
     * how many tasks were evicted; a failed resize leaves capacity unchanged.
     */
    public synchronized int resize(int newCapacity, long currentTick) {
        capacity = requireCapacity(newCapacity);
        int evictedNow = 0;
        while (entries.size() > capacity) {
            Entry victim = weakest(currentTick);
            entries.remove(victim.task().key());
            evicted++;
            evictedNow++;
        }
        return evictedNow;
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized int capacity() {
        return capacity;
    }

    public synchronized int remainingCapacity() {
        return capacity - entries.size();
    }

    public synchronized boolean isFull() {
        return entries.size() >= capacity;
    }

    /** Whether {@code key} is queued (not counting in-flight leases). */
    public synchronized boolean contains(ChunkKey key) {
        Objects.requireNonNull(key, "key");
        return entries.containsKey(key);
    }

    /** Whether {@code key} is queued or in flight — i.e. already tracked. */
    public synchronized boolean isTracked(ChunkKey key) {
        Objects.requireNonNull(key, "key");
        return entries.containsKey(key) || inFlight.containsKey(key);
    }

    public synchronized Stats stats() {
        return new Stats(offered, accepted, duplicates, rejectedFull, evicted,
                cancelled, cleared, expired, drained, completed,
                entries.size(), capacity, inFlight.size(), maxObservedSize);
    }

    public int maxTasksPerTick() {
        return maxTasksPerTick;
    }

    public int maxCostPerTick() {
        return maxCostPerTick;
    }

    public long agingIntervalTicks() {
        return agingIntervalTicks;
    }

    public int maxInFlight() {
        return maxInFlight;
    }

    public long maxWaitTicks() {
        return maxWaitTicks;
    }

    /** Ticks waited at {@code currentTick}, clamped at 0, overflow-saturating. */
    private static long waitedTicks(WorldgenTask task, long currentTick) {
        if (currentTick <= task.enqueuedTick()) {
            return 0L;
        }
        long waited = currentTick - task.enqueuedTick();
        // currentTick > enqueuedTick, so a negative difference is overflow
        // (absurd tick values); saturate instead of clamping the wait to 0.
        return waited < 0 ? Long.MAX_VALUE : waited;
    }

    private boolean isExpired(WorldgenTask task, long currentTick) {
        return maxWaitTicks > 0 && waitedTicks(task, currentTick) > maxWaitTicks;
    }

    /** Base priority plus capped aging bonus, as an ordinal. */
    private int effectivePriority(WorldgenTask task, long currentTick) {
        int base = task.priority().ordinal();
        if (agingIntervalTicks == 0 || base == TaskPriority.URGENT.ordinal()) {
            return base;
        }
        long bonus = waitedTicks(task, currentTick) / agingIntervalTicks;
        if (bonus >= TaskPriority.URGENT.ordinal() - base) {
            return TaskPriority.URGENT.ordinal();
        }
        return base + (int) bonus;
    }

    /** Highest effective priority; FIFO (lowest sequence) breaks ties. */
    private Entry strongest(long currentTick) {
        Entry best = null;
        int bestPriority = -1;
        for (Entry entry : entries.values()) {
            int priority = effectivePriority(entry.task(), currentTick);
            if (best == null || priority > bestPriority
                    || (priority == bestPriority && entry.sequence() < best.sequence())) {
                best = entry;
                bestPriority = priority;
            }
        }
        return best;
    }

    /** Lowest effective priority; newest (highest sequence) breaks ties. */
    private Entry weakest(long currentTick) {
        Entry worst = null;
        int worstPriority = Integer.MAX_VALUE;
        for (Entry entry : entries.values()) {
            int priority = effectivePriority(entry.task(), currentTick);
            if (worst == null || priority < worstPriority
                    || (priority == worstPriority && entry.sequence() > worst.sequence())) {
                worst = entry;
                worstPriority = priority;
            }
        }
        return worst;
    }
}
