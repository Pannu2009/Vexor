package com.arzh.vexor.chronictick.ai;

/**
 * One unit of entity behaviour managed by {@link GoalSelector}.
 *
 * <p>Clean-room design notes: a goal is a small state machine with three
 * questions ({@link #canStart}, {@link #canContinue}) and three actions
 * ({@link #start}, {@link #tick}, {@link #stop}). It knows nothing about any
 * game classes; the host entity supplies whatever state the goal closes over.
 *
 * <p>All methods are called on the tick thread that owns the selector.
 * Implementations must not register or remove goals from inside a callback.
 */
public interface TickGoal {

    /** Why a running goal was stopped. */
    enum StopReason {
        /** {@link #canContinue} returned false: the goal finished on its own. */
        FINISHED,
        /** A higher-priority goal took over a shared mutex group. */
        INTERRUPTED,
        /** The goal was removed from its selector while running. */
        REMOVED,
        /** The goal (or the whole selector) was disabled while running. */
        DISABLED
    }

    /** Unique (per selector) human-readable name, used for lookup and debugging. */
    String name();

    /**
     * Priority: a LOWER number is more important. Priority 0 beats priority 5.
     * Equal priorities never preempt each other; registration order breaks ties
     * when both are candidates for a free mutex group.
     */
    int priority();

    /**
     * Bitmask of mutex groups this goal occupies while running (for example
     * bit 0 = movement, bit 1 = looking, bit 2 = interaction). Two running
     * goals may never share a set bit. {@code 0} means the goal conflicts
     * with nothing and can always run alongside others.
     */
    int mutexMask();

    /**
     * Cheap-or-expensive test for whether this goal wants to start now.
     * The selector throttles how often it asks; see {@link #checkIntervalTicks()}.
     */
    boolean canStart(long tick);

    /**
     * Whether a running goal should keep going. Returning false stops the
     * goal with {@link StopReason#FINISHED} and starts its full cooldown.
     */
    default boolean canContinue(long tick) {
        return canStart(tick);
    }

    /** Called once when the goal becomes running, before its first {@link #tick}. */
    void start(long tick);

    /** Called every tick while running, in ascending priority order. */
    void tick(long tick);

    /** Called once when the goal stops being running, for any reason. */
    void stop(long tick, StopReason reason);

    /**
     * Whether a higher-priority goal may interrupt this one to take a shared
     * mutex group. Non-interruptible goals run to completion (or until
     * disabled/removed) once started.
     */
    default boolean interruptible() {
        return true;
    }

    /**
     * Ticks the goal must wait after stopping before it may start again.
     * An interrupted goal only serves half of this (rounded up), so it can
     * resume soon after whatever preempted it finishes.
     */
    default long cooldownTicks() {
        return 0L;
    }

    /**
     * Minimum ticks between {@link #canStart} polls while idle, and between
     * {@link #canContinue} polls while running. Raise this for goals whose
     * condition test scans blocks or entities. Must be at least 1.
     */
    default long checkIntervalTicks() {
        return 1L;
    }
}
