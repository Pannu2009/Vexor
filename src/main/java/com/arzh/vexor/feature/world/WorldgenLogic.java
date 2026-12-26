package com.arzh.vexor.feature.world;

/**
 * Pure worldgen budget decision. No Minecraft classes, no threads, no clock:
 * the adapter supplies plain counts/timings for this tick and admits at most
 * {@link Decision#admitted()} of its queued worldgen tasks, in its own
 * existing order. This class only paces <em>when</em> queued work starts; it
 * never drops, reorders, or alters a task, and it never touches the seed,
 * random source, noise, or generation stages, so pacing alone cannot change
 * what a chunk generates. (The adapter must keep that true: deferral may
 * delay a task, never skip or reorder it relative to tasks it depends on.)
 *
 * <p>Off until parity: throttling is active only when the policy is both
 * enabled <em>and</em> seed-parity has been proven (identical seed hashes
 * with the feature on and off). Until then, and whenever the policy is
 * disabled, the decision is vanilla pace — admit everything pending.
 *
 * <p>Invariants when throttling is active:
 * <ul>
 *   <li><b>Urgent work is never throttled.</b> Tasks the adapter marks
 *       urgent (spawn, teleport, the chunk a player is standing in /
 *       waiting on) are always admitted, past every cap below. The adapter
 *       is responsible for marking them; unmarked work is deferrable.</li>
 *   <li><b>Progress guarantee.</b> If work is pending and nothing was
 *       admitted, one task is admitted anyway — budgets throttle, they
 *       never freeze world loading. The single exception is
 *       {@link Pressure#EMERGENCY}, where only urgent work starts, so a
 *       server already at the edge is not pushed over it by deferrable
 *       generation.</li>
 *   <li><b>Deferrable admission bound (not a total queue bound).</b>
 *       Deferrable admissions respect an in-flight bound derived from
 *       core count ({@link #workerSlots(int)} workers, one running plus
 *       one queued each). Urgent work, the single progress task, and
 *       vanilla pace (disabled / seed parity unproven) deliberately
 *       admit past that bound, so total in-flight work can exceed
 *       {@code queueCapacity()} — docs must never claim otherwise. This
 *       class creates no threads; the bound only sizes deferrable
 *       admission.</li>
 *   <li><b>Pressure pauses deferrable work.</b> When the average tick is
 *       over the 50&nbsp;ms tick budget, or heap use is at/over 80%, only
 *       urgent work (plus the progress task) starts.</li>
 *   <li><b>Bad input never crashes and never zero-progresses.</b> Config
 *       values are clamped to safe defaults; unknown pressure signals
 *       (non-positive average tick, {@code NaN} heap fraction) are ignored
 *       rather than treated as pressure.</li>
 * </ul>
 *
 * <p>All numbers here are starting budgets to be proven or corrected by the
 * benchmark gate, not measured results.
 */
public final class WorldgenLogic {

    /** Off by default, and stays vanilla-paced until seed parity is proven. */
    public static final boolean DEFAULT_ENABLED = false;

    /** Starting per-tick admission cap for deferrable worldgen tasks. */
    public static final int DEFAULT_MAX_PER_TICK = 4;

    /** Hard cap so a bad config value cannot admit a whole burst at once. */
    public static final int MAX_PER_TICK_CAP = 64;

    /**
     * Starting per-tick time slice for admitting/starting deferrable
     * worldgen work: 5 ms of the 50 ms tick. Admission tapers as the slice
     * is consumed; it is not a promise about generation cost itself.
     */
    public static final long DEFAULT_BUDGET_NANOS = 5_000_000L; // 5 ms

    /** A slice larger than one whole tick (50 ms) is a config error. */
    public static final long MAX_BUDGET_NANOS = 50_000_000L; // 50 ms

    /** Deferrable in-flight bound per worker slot; urgent/progress/vanilla-pace admissions may exceed it. */
    public static final int QUEUE_PER_WORKER = 2;

    /** Average tick over the 20 TPS budget: pause deferrable work. */
    public static final long SERVER_HEAVY_TICK_NANOS = 50_000_000L; // 50 ms

    /** Average tick at/over twice the budget (&le;10 TPS): urgent only. */
    public static final long EMERGENCY_TICK_NANOS = 100_000_000L; // 100 ms

    /** Heap fraction at/over which deferrable work pauses. */
    public static final double HEAP_PRESSURE_FRACTION = 0.80;

    /** Heap fraction at/over which only urgent work starts. */
    public static final double HEAP_EMERGENCY_FRACTION = 0.95;

    private WorldgenLogic() {}

    /** How hard the server is already working, from adapter-supplied facts. */
    public enum Pressure {
        /** Deferrable worldgen may start within budget. */
        NORMAL,
        /** Over tick budget or heap pressure: urgent + progress only. */
        SERVER_HEAVY,
        /** Far over budget / heap near full: urgent only, no progress task. */
        EMERGENCY
    }

    /** Why the decision admitted what it did; for diagnostics, not control. */
    public enum Reason {
        /** Nothing was pending. */
        NOTHING_PENDING,
        /** Disabled or seed parity unproven: vanilla pace, admit all. */
        VANILLA_PACE,
        /** Everything pending fit inside every budget. */
        WITHIN_BUDGET,
        /** Per-tick count cap was the binding limit. */
        COUNT_CAP,
        /** Remaining time slice was the binding limit. */
        TIME_BUDGET,
        /** In-flight/queue bound was the binding limit. */
        QUEUE_FULL,
        /** Server-heavy: deferrable work paused this tick. */
        SERVER_PRESSURE,
        /** Emergency: only urgent work admitted. */
        EMERGENCY,
        /** Budgets admitted nothing, so the progress task was let through. */
        PROGRESS_GUARANTEE,
        /** Urgent work exceeded the budgets and was admitted anyway. */
        URGENT_BYPASS
    }

    /**
     * Immutable policy snapshot. Construct via {@link #defaults()} or
     * {@link #of(boolean, boolean, int, long, int)}; numeric fields are
     * always clamped to safe ranges, so a bad config value can neither
     * crash nor zero-progress world loading.
     *
     * @param cores logical cores available to the process; {@code <= 0}
     *              means unknown and is treated conservatively as a
     *              single worker slot
     */
    public record Policy(boolean enabled, boolean seedParityProven,
                         int maxPerTick, long budgetNanos, int cores) {
        public Policy {
            maxPerTick = clampMaxPerTick(maxPerTick);
            budgetNanos = clampBudgetNanos(budgetNanos);
            cores = Math.max(0, Math.min(cores, 1024));
        }

        /** The shipped default: disabled, parity unproven, vanilla pace. */
        public static Policy defaults() {
            return new Policy(DEFAULT_ENABLED, false,
                    DEFAULT_MAX_PER_TICK, DEFAULT_BUDGET_NANOS, 0);
        }

        public static Policy of(boolean enabled, boolean seedParityProven,
                                int maxPerTick, long budgetNanos, int cores) {
            return new Policy(enabled, seedParityProven,
                    maxPerTick, budgetNanos, cores);
        }

        /** Throttling applies only when enabled <em>and</em> parity-proven. */
        public boolean throttlingActive() {
            return enabled && seedParityProven;
        }

        /** Background worker slots this policy admits work for. */
        public int workerSlots() {
            return WorldgenLogic.workerSlots(cores);
        }

        /** Max tasks running + queued at once under this policy. */
        public int queueCapacity() {
            return workerSlots() * QUEUE_PER_WORKER;
        }
    }

    /**
     * Plain facts about this tick, supplied by the adapter. Counts are
     * clamped non-negative and {@code urgentPending} never exceeds
     * {@code pending}. Pressure signals keep their "unknown" sentinels:
     * {@code avgTickNanos <= 0} or a {@code NaN} {@code heapFraction}
     * means "not measured" and is ignored, never read as pressure.
     *
     * @param elapsedNanos time already spent this tick on work this
     *                     budget governs (adapter-measured; this class
     *                     reads no clock)
     */
    public record Load(int pending, int urgentPending, int inFlight,
                       long elapsedNanos, long avgTickNanos,
                       double heapFraction) {
        public Load {
            pending = Math.max(0, pending);
            urgentPending = Math.max(0, Math.min(urgentPending, pending));
            inFlight = Math.max(0, inFlight);
            elapsedNanos = Math.max(0L, elapsedNanos);
        }

        /** Convenience for callers with no pressure measurement yet. */
        public static Load of(int pending, int urgentPending, int inFlight,
                              long elapsedNanos) {
            return new Load(pending, urgentPending, inFlight,
                    elapsedNanos, 0L, Double.NaN);
        }
    }

    /** The budget decision: admit this many queued tasks now, and why. */
    public record Decision(int admitted, Reason reason) {
        public Decision {
            admitted = Math.max(0, admitted);
            if (reason == null) reason = Reason.WITHIN_BUDGET;
        }

        /** Tasks left queued after this decision, given what was pending. */
        public int deferred(int pending) {
            return Math.max(0, pending - admitted);
        }
    }

    /** Bad config (&le;0) falls back to the default; huge values clamp. */
    public static int clampMaxPerTick(int maxPerTick) {
        if (maxPerTick <= 0) return DEFAULT_MAX_PER_TICK;
        return Math.min(maxPerTick, MAX_PER_TICK_CAP);
    }

    /** Bad config (&le;0) falls back to the default; huge values clamp. */
    public static long clampBudgetNanos(long budgetNanos) {
        if (budgetNanos <= 0) return DEFAULT_BUDGET_NANOS;
        return Math.min(budgetNanos, MAX_BUDGET_NANOS);
    }

    /**
     * Worker slots for worldgen admission: {@code clamp(cores - 2, 1, 4)}.
     * Two cores are left for the server/render threads, so the 2-core
     * target machine gets exactly one slot; unknown core count also gets
     * one. This sizes admission only — no thread is created here.
     */
    public static int workerSlots(int cores) {
        if (cores <= 0) return 1;
        return Math.max(1, Math.min(cores - 2, 4));
    }

    /**
     * Classify server pressure from measured facts. Unknown signals
     * ({@code avgTickNanos <= 0}, {@code NaN} heap) are ignored; a heap
     * fraction above 1.0 is treated as full. Either signal alone can
     * raise the level; neither can lower the other's verdict.
     */
    public static Pressure pressure(long avgTickNanos, double heapFraction) {
        boolean emergency = avgTickNanos >= EMERGENCY_TICK_NANOS
                || (!Double.isNaN(heapFraction)
                        && heapFraction >= HEAP_EMERGENCY_FRACTION);
        if (emergency) return Pressure.EMERGENCY;
        boolean heavy = avgTickNanos > SERVER_HEAVY_TICK_NANOS
                || (!Double.isNaN(heapFraction)
                        && heapFraction >= HEAP_PRESSURE_FRACTION);
        return heavy ? Pressure.SERVER_HEAVY : Pressure.NORMAL;
    }

    /**
     * Decide how many queued worldgen tasks may start this tick.
     * A {@code null} policy means the shipped default (vanilla pace);
     * a {@code null} load means nothing is pending.
     */
    public static Decision decide(Policy policy, Load load) {
        if (load == null || load.pending() == 0) {
            return new Decision(0, Reason.NOTHING_PENDING);
        }
        Policy p = policy == null ? Policy.defaults() : policy;
        int pending = load.pending();
        int urgent = load.urgentPending();

        if (!p.throttlingActive()) {
            return new Decision(pending, Reason.VANILLA_PACE);
        }

        Pressure pressure = pressure(load.avgTickNanos(), load.heapFraction());
        if (pressure == Pressure.EMERGENCY) {
            // Urgent only: no progress task on top of a server at the edge.
            return new Decision(urgent, Reason.EMERGENCY);
        }
        if (pressure == Pressure.SERVER_HEAVY) {
            // Deferrable work pauses; urgent still goes, and if nothing
            // urgent exists one progress task keeps loading moving.
            int admitted = Math.max(urgent, 1);
            return new Decision(Math.min(pending, admitted),
                    Reason.SERVER_PRESSURE);
        }

        int countCap = p.maxPerTick();
        int timeCap = timeCap(p, load.elapsedNanos());
        int queueRoom = Math.max(0, p.queueCapacity() - load.inFlight());
        int allowance = Math.min(countCap, Math.min(timeCap, queueRoom));

        int admitted = Math.max(urgent, allowance);
        if (admitted == 0) {
            // Progress guarantee: budgets throttle, never freeze loading.
            return new Decision(1, Reason.PROGRESS_GUARANTEE);
        }
        admitted = Math.min(pending, admitted);
        if (admitted == pending) {
            return new Decision(admitted, Reason.WITHIN_BUDGET);
        }
        if (urgent > allowance) {
            return new Decision(admitted, Reason.URGENT_BYPASS);
        }
        // Name the binding budget for diagnostics. A budget only "binds"
        // when it is strictly below the count cap (at a full time slice
        // timeCap == countCap, and that is the count cap binding, not
        // time); queue wins a tie against time.
        Reason binding = queueRoom == allowance && queueRoom < countCap
                        && queueRoom <= timeCap ? Reason.QUEUE_FULL
                : timeCap == allowance && timeCap < countCap
                        ? Reason.TIME_BUDGET
                : Reason.COUNT_CAP;
        return new Decision(admitted, binding);
    }

    /** Convenience: just the admission count from {@link #decide}. */
    public static int admit(Policy policy, Load load) {
        return decide(policy, load).admitted();
    }

    /**
     * Count cap tapered by the unconsumed fraction of the time slice:
     * full cap at the start of the slice, zero once it is spent. Floor,
     * not ceil, so a nearly-spent slice admits nothing deferrable; the
     * progress guarantee in {@link #decide} covers the zero case.
     */
    private static int timeCap(Policy policy, long elapsedNanos) {
        long budget = policy.budgetNanos();
        if (elapsedNanos >= budget) return 0;
        double remainingFraction = 1.0 - (double) elapsedNanos / (double) budget;
        return (int) (policy.maxPerTick() * remainingFraction);
    }

    /** Plain-words diagnostic of the policy; starting budgets, unproven. */
    public static String explain(Policy policy) {
        Policy p = policy == null ? Policy.defaults() : policy;
        if (!p.throttlingActive()) {
            return "Worldgen pacing off ("
                    + (!p.enabled() ? "disabled" : "seed parity not proven yet")
                    + "): chunks generate at vanilla pace.";
        }
        return "Worldgen pacing on: up to " + p.maxPerTick()
                + " deferrable tasks per tick inside a "
                + (p.budgetNanos() / 1_000_000L) + " ms slice, deferrable in-flight bound "
                + p.queueCapacity() + " (" + p.workerSlots()
                + " worker slot(s); urgent/progress may exceed it); urgent chunks always go, deferrable "
                + "work pauses while the server is over its tick budget. "
                + "Starting budgets, to be proven by benchmark.";
    }
}
