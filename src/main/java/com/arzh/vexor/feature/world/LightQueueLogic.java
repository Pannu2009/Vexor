package com.arzh.vexor.feature.world;

/**
 * Pure light-update queue coalescing decision. No Minecraft classes: the
 * adapter supplies plain facts (a packed section/chunk key, reason flags,
 * priority, arrival time) and acts on the returned decision. This class
 * owns no queue, thread, or world state.
 *
 * <p>Scope is scheduling only. Vanilla still propagates all light; nothing
 * here computes, caches, or alters a light value. Coalescing is safe only
 * under one adapter contract: <b>dispatch re-reads current world state</b>
 * instead of replaying a snapshot captured at enqueue time. Under that
 * contract, N updates for one key while an entry is pending need only one
 * dispatch, because that dispatch observes the latest state.
 *
 * <p>The one case that must never coalesce is an update arriving while its
 * key is already in flight: the in-flight work may already have read the
 * pre-update state, so folding the new update into it could lose it and
 * leave a permanently dark (or bright) section. Such an update becomes a
 * follow-up entry that dispatches after the in-flight work completes, and
 * further updates coalesce into that follow-up.
 *
 * <p>Fail-open by construction: disabled, unknown reason, bad counts, or a
 * full queue always mean {@link Decision#BYPASS_TO_VANILLA} — hand the
 * update to vanilla's own queue immediately. Work is never dropped, never
 * evicted to make room, and a duplicate dispatch is always preferred over
 * a lost update. A bypass must go through vanilla's queue, not run
 * concurrently in the adapter, so ordering against in-flight work stays
 * vanilla's problem exactly as it is without VEXOR.
 */
public final class LightQueueLogic {

    /** Off until the adapter is wired and measured; vanilla light queueing is the default. */
    public static final boolean DEFAULT_ENABLED = false;

    /** Default bound on pending entries (pending plus follow-ups). */
    public static final int DEFAULT_CAPACITY = 16_384;

    /** Hard cap so a bad config value cannot claim unbounded memory. */
    public static final int MAX_CAPACITY = 16_384;

    /**
     * Default quiet window: a pending entry is dispatchable once no new
     * update for its key has arrived for this long, so a burst collapses
     * into one dispatch after it settles instead of one per update.
     */
    public static final long DEFAULT_QUIET_WINDOW_NANOS = 5_000_000L; // 5 ms

    /**
     * Default hard deadline from first arrival. The ageing anchor is the
     * first arrival and is never reset by coalescing, so a key under a
     * continuous stream of updates still dispatches by this bound instead
     * of being deferred forever.
     */
    public static final long DEFAULT_MAX_WAIT_NANOS = 50_000_000L; // 50 ms

    /** Hard cap on the deadline; light staleness stays well under a quarter second. */
    public static final long MAX_WAIT_CAP_NANOS = 250_000_000L; // 250 ms

    // Reason flags. An update must carry at least one known flag; zero or
    // any unknown bit means the adapter cannot prove coalescing is safe
    // for it, so it bypasses to vanilla.
    public static final int REASON_BLOCK_CHANGE = 1;
    public static final int REASON_SKY_LIGHT = 1 << 1;
    public static final int REASON_BLOCK_LIGHT = 1 << 2;
    public static final int REASON_CHUNK_LOAD = 1 << 3;
    public static final int REASON_NEIGHBOUR = 1 << 4;
    public static final int REASON_UNKNOWN = 1 << 5;

    private static final int KNOWN_REASONS = REASON_BLOCK_CHANGE | REASON_SKY_LIGHT
            | REASON_BLOCK_LIGHT | REASON_CHUNK_LOAD | REASON_NEIGHBOUR;

    private LightQueueLogic() {}

    /** Dispatch urgency. Declaration order is increasing urgency. */
    public enum Priority { BACKGROUND, NORMAL, URGENT }

    /** Lifecycle of the entry the adapter holds for one key. */
    public enum State {
        /** Queued, not yet dispatched; new updates coalesce into it. */
        PENDING,
        /** Dispatched and being processed; new updates must not fold into it. */
        IN_FLIGHT,
        /**
         * In flight, with one follow-up already queued behind it; new
         * updates coalesce into the follow-up. In this state the entry's
         * reason flags, priority, and arrival times describe the
         * follow-up, not the in-flight work.
         */
        IN_FLIGHT_WITH_FOLLOW_UP
    }

    /** What the adapter should do with one incoming light update. */
    public enum Decision {
        /** No entry for this key and the queue has room: create a pending entry. */
        ENQUEUE,
        /** An entry (or follow-up) already covers this key: merge into it, no new entry. */
        COALESCE,
        /** As {@link #COALESCE}, and the incoming priority raises the entry's. */
        COALESCE_AND_PROMOTE,
        /** Key is in flight with no follow-up yet: queue exactly one follow-up behind it. */
        QUEUE_AFTER_IN_FLIGHT,
        /**
         * Do not hold this update at all: hand it to vanilla's queue now.
         * Covers disabled, unknown reason, inconsistent input, and a full
         * queue. Never a drop.
         */
        BYPASS_TO_VANILLA
    }

    /**
     * Immutable policy snapshot. Construct via {@link #defaults()} or
     * {@link #of(boolean, int, long, long)}; values are always clamped:
     * capacity to {@code [0, MAX_CAPACITY]} (0 means everything bypasses),
     * max wait to {@code [0, MAX_WAIT_CAP_NANOS]}, and the quiet window to
     * {@code [0, maxWait]} so the deadline always wins.
     */
    public record Policy(boolean enabled, int capacity,
                         long quietWindowNanos, long maxWaitNanos) {
        public Policy {
            capacity = Math.max(0, Math.min(capacity, MAX_CAPACITY));
            maxWaitNanos = Math.max(0L, Math.min(maxWaitNanos, MAX_WAIT_CAP_NANOS));
            quietWindowNanos = Math.max(0L, Math.min(quietWindowNanos, maxWaitNanos));
        }

        /** The shipped default: disabled, vanilla light queueing. */
        public static Policy defaults() {
            return new Policy(DEFAULT_ENABLED, DEFAULT_CAPACITY,
                    DEFAULT_QUIET_WINDOW_NANOS, DEFAULT_MAX_WAIT_NANOS);
        }

        public static Policy of(boolean enabled, int capacity,
                                long quietWindowNanos, long maxWaitNanos) {
            return new Policy(enabled, capacity, quietWindowNanos, maxWaitNanos);
        }
    }

    /**
     * One incoming light update. {@code sectionKey} is the adapter's packed
     * section (or chunk) key; every {@code long} value is a valid key,
     * including 0. {@code arrivedNanos} is a monotonic-clock reading
     * (e.g. {@code System.nanoTime()}), which may be negative. A
     * {@code null} priority is treated as {@link Priority#URGENT} so an
     * unclassified update is dispatched promptly rather than held back.
     */
    public record Incoming(long sectionKey, int reasonFlags,
                           Priority priority, long arrivedNanos) {
        public Incoming {
            if (priority == null) priority = Priority.URGENT;
        }
    }

    /**
     * The adapter's entry for one key. {@code firstArrivedNanos} is the
     * ageing anchor and never moves once set; {@code lastArrivedNanos}
     * tracks the most recent coalesced update for the quiet window.
     * Unknowns normalise toward dispatching, not holding: a {@code null}
     * priority becomes {@link Priority#URGENT}, a {@code null} state
     * becomes {@link State#IN_FLIGHT} (so a new update queues a follow-up
     * instead of risking a lost fold-in), a negative coalesced count
     * becomes 0, and {@code lastArrivedNanos} is raised to at least
     * {@code firstArrivedNanos}.
     */
    public record Pending(long sectionKey, int reasonFlags, Priority priority,
                          State state, long firstArrivedNanos,
                          long lastArrivedNanos, int coalescedCount) {
        public Pending {
            if (priority == null) priority = Priority.URGENT;
            if (state == null) state = State.IN_FLIGHT;
            if (lastArrivedNanos < firstArrivedNanos) lastArrivedNanos = firstArrivedNanos;
            if (coalescedCount < 0) coalescedCount = 0;
        }
    }

    /** True when every set reason bit is known and at least one is set. */
    public static boolean reasonsKnown(int reasonFlags) {
        return reasonFlags != 0 && (reasonFlags & ~KNOWN_REASONS) == 0;
    }

    /**
     * Core coalescing decision for one incoming update.
     *
     * @param policy       current policy; {@code null} or disabled bypasses
     * @param existing     the adapter's entry for {@code incoming}'s key, or
     *                     {@code null} if none; an entry for a different key
     *                     is treated as absent
     * @param incoming     the update being decided; {@code null} bypasses
     * @param pendingCount entries currently held (pending plus follow-ups,
     *                     not counting in-flight work with no follow-up);
     *                     negative means the adapter's bookkeeping is
     *                     inconsistent, so the update bypasses rather than
     *                     trusting the count. Coalescing into an existing
     *                     entry needs no room and is allowed at capacity;
     *                     a new entry or follow-up at capacity bypasses.
     */
    public static Decision decide(Policy policy, Pending existing,
                                  Incoming incoming, int pendingCount) {
        if (policy == null || !policy.enabled() || incoming == null) {
            return Decision.BYPASS_TO_VANILLA;
        }
        if (!reasonsKnown(incoming.reasonFlags()) || pendingCount < 0) {
            return Decision.BYPASS_TO_VANILLA;
        }
        if (existing == null || existing.sectionKey() != incoming.sectionKey()) {
            return pendingCount < policy.capacity()
                    ? Decision.ENQUEUE : Decision.BYPASS_TO_VANILLA;
        }
        return switch (existing.state()) {
            case PENDING, IN_FLIGHT_WITH_FOLLOW_UP ->
                    incoming.priority().ordinal() > existing.priority().ordinal()
                            ? Decision.COALESCE_AND_PROMOTE : Decision.COALESCE;
            case IN_FLIGHT -> pendingCount < policy.capacity()
                    ? Decision.QUEUE_AFTER_IN_FLIGHT : Decision.BYPASS_TO_VANILLA;
        };
    }

    /** Fresh pending entry for an {@link Decision#ENQUEUE} update. */
    public static Pending newEntry(Incoming incoming) {
        if (incoming == null) return null;
        return new Pending(incoming.sectionKey(), incoming.reasonFlags(),
                incoming.priority(), State.PENDING,
                incoming.arrivedNanos(), incoming.arrivedNanos(), 0);
    }

    /**
     * Entry after folding {@code incoming} into {@code existing}, for
     * {@link Decision#COALESCE} / {@link Decision#COALESCE_AND_PROMOTE}:
     * reason flags union, priority is the higher of the two, the ageing
     * anchor ({@code firstArrivedNanos}) is kept, the last-arrival moves
     * forward to the incoming time, and the coalesced count increments
     * (saturating, never wrapping). Defensive on misuse: a {@code null} or
     * key-mismatched {@code existing} yields a fresh entry for the
     * incoming update, so the update is never lost.
     */
    public static Pending merge(Pending existing, Incoming incoming) {
        if (incoming == null) return existing;
        if (existing == null || existing.sectionKey() != incoming.sectionKey()) {
            return newEntry(incoming);
        }
        Priority priority = incoming.priority().ordinal() > existing.priority().ordinal()
                ? incoming.priority() : existing.priority();
        int count = existing.coalescedCount() == Integer.MAX_VALUE
                ? Integer.MAX_VALUE : existing.coalescedCount() + 1;
        return new Pending(existing.sectionKey(),
                existing.reasonFlags() | incoming.reasonFlags(),
                priority, existing.state(),
                existing.firstArrivedNanos(),
                Math.max(existing.lastArrivedNanos(), incoming.arrivedNanos()),
                count);
    }

    /**
     * Entry for a {@link Decision#QUEUE_AFTER_IN_FLIGHT} update: the key
     * stays in flight and the follow-up's flags, priority, and arrival
     * times replace the in-flight ones (see
     * {@link State#IN_FLIGHT_WITH_FOLLOW_UP}). The follow-up's ageing
     * anchor is its own arrival, not the in-flight work's.
     */
    public static Pending asFollowUp(Incoming incoming) {
        if (incoming == null) return null;
        return new Pending(incoming.sectionKey(), incoming.reasonFlags(),
                incoming.priority(), State.IN_FLIGHT_WITH_FOLLOW_UP,
                incoming.arrivedNanos(), incoming.arrivedNanos(), 0);
    }

    /** Mark a pending entry dispatched. Other states pass through unchanged. */
    public static Pending markInFlight(Pending pending) {
        if (pending == null || pending.state() != State.PENDING) return pending;
        return new Pending(pending.sectionKey(), pending.reasonFlags(),
                pending.priority(), State.IN_FLIGHT,
                pending.firstArrivedNanos(), pending.lastArrivedNanos(),
                pending.coalescedCount());
    }

    /**
     * Entry remaining after in-flight work for its key completes: a queued
     * follow-up becomes an ordinary pending entry (keeping its own ageing
     * anchor, so time spent waiting behind the in-flight work counts
     * toward its deadline), and anything else leaves nothing behind.
     * Returns {@code null} when no entry remains.
     */
    public static Pending completeInFlight(Pending pending) {
        if (pending == null || pending.state() != State.IN_FLIGHT_WITH_FOLLOW_UP) {
            return null;
        }
        return new Pending(pending.sectionKey(), pending.reasonFlags(),
                pending.priority(), State.PENDING,
                pending.firstArrivedNanos(), pending.lastArrivedNanos(),
                pending.coalescedCount());
    }

    /**
     * Whether a pending entry may dispatch at {@code nowNanos} (same
     * monotonic clock as the arrival times). Dispatchable when any of:
     * the policy is off (do not hold work VEXOR no longer owns), the entry
     * is urgent, the hard deadline from first arrival has passed, or the
     * quiet window since the last coalesced update has elapsed. A clock
     * reading before the recorded arrivals dispatches immediately rather
     * than holding for an unknown duration. Entries that are not
     * {@link State#PENDING} are never dispatchable here — a follow-up
     * waits for {@link #completeInFlight(Pending)} first.
     */
    public static boolean isReady(Policy policy, Pending pending, long nowNanos) {
        if (pending == null || pending.state() != State.PENDING) return false;
        if (policy == null || !policy.enabled()) return true;
        if (pending.priority() == Priority.URGENT) return true;
        if (nowNanos < pending.firstArrivedNanos()
                || nowNanos < pending.lastArrivedNanos()) return true;
        if (nowNanos - pending.firstArrivedNanos() >= policy.maxWaitNanos()) return true;
        return nowNanos - pending.lastArrivedNanos() >= policy.quietWindowNanos();
    }

    /**
     * Priority to schedule by at {@code nowNanos}: an entry past its hard
     * deadline is promoted to {@link Priority#URGENT} so ageing beats
     * newer, nominally higher-priority work and nothing starves. Unknown
     * input is urgent rather than deprioritised.
     */
    public static Priority effectivePriority(Policy policy, Pending pending, long nowNanos) {
        if (pending == null) return Priority.URGENT;
        if (policy != null && policy.enabled()
                && nowNanos - pending.firstArrivedNanos() >= policy.maxWaitNanos()) {
            return Priority.URGENT;
        }
        return pending.priority();
    }

    /** Plain-words diagnostic for logs / {@code explain()} output. */
    public static String explain(Policy policy) {
        if (policy == null || !policy.enabled()) {
            return "Light queue: vanilla (coalescing off by default; "
                    + "vanilla propagates all light either way).";
        }
        return "Light queue: duplicate light updates per section coalesce "
                + "into one dispatch (capacity " + policy.capacity()
                + ", quiet window " + policy.quietWindowNanos() / 1_000_000L
                + " ms, max wait " + policy.maxWaitNanos() / 1_000_000L
                + " ms). Updates arriving during in-flight work queue one "
                + "follow-up; overflow and unknown updates go straight to "
                + "vanilla. Vanilla still propagates all light.";
    }
}
