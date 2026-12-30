package com.arzh.vexor.chronictick.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Clean-room hopper transfer planner.
 *
 * <p>The planner is a pure decision layer: callers hand it immutable snapshots
 * of a source and a destination inventory plus a monotonically increasing
 * version number for each, and it answers with at most one planned move.
 * It never touches a live inventory itself, so it can be unit tested and
 * reused behind any block-entity implementation.
 *
 * <p>Three ideas keep idle hoppers cheap:
 * <ol>
 *   <li><b>Cooldown</b> - after a successful move a hopper may not move again
 *       until {@code cooldownTicks} have passed.</li>
 *   <li><b>Version cache</b> - a scan that found nothing is remembered against
 *       the exact source/destination/filter versions it saw. While those
 *       versions are unchanged the answer cannot change, so later calls
 *       return {@link Status#CACHED_NO_MOVE} without rescanning any slot.</li>
 *   <li><b>Idle backoff + wake</b> - repeated empty scans sleep for a doubling
 *       interval (capped). An inventory-change event calls {@link #wake(long)}
 *       to drop the cached answer immediately; the success cooldown is still
 *       honoured.</li>
 * </ol>
 *
 * <p>Destination choice prefers topping up the slot that accepted the last
 * item (the "hint"), then any other mergeable slot, then the first empty
 * slot. Source choice is plain slot order, which keeps extraction fair and
 * predictable.
 *
 * <p>Not thread-safe: like the tick loop it serves, use one planner per
 * thread (typically the server thread).
 */
public final class HopperTransferPlanner {

    public enum Status {
        /** A move was planned; see {@link Result#move()}. */
        MOVE,
        /** Still inside the post-success cooldown. */
        COOLDOWN,
        /** Versions unchanged since a scan that found nothing; no rescan done. */
        CACHED_NO_MOVE,
        /** Source held no items at all. */
        EMPTY_SOURCE,
        /** Source had items but the filter rejected every one. */
        FILTERED_OUT,
        /** A movable item exists but the destination has no room for it. */
        NO_ROOM
    }

    /** One inventory slot in a snapshot. {@code itemId == null} means empty. */
    public record Slot(String itemId, int count, int capacity) {
        public Slot {
            if (capacity < 0) {
                throw new IllegalArgumentException("capacity < 0");
            }
            if (itemId == null) {
                if (count != 0) {
                    throw new IllegalArgumentException("empty slot must have count 0");
                }
            } else if (count <= 0 || count > capacity) {
                throw new IllegalArgumentException("count out of range: " + count + "/" + capacity);
            }
        }

        public static Slot empty(int capacity) {
            return new Slot(null, 0, capacity);
        }

        public boolean isEmpty() {
            return itemId == null;
        }

        public int space() {
            return capacity - count;
        }

        /** True if this slot can take at least one more of {@code item}. */
        public boolean canAccept(String item) {
            return space() > 0 && (itemId == null || itemId.equals(item));
        }
    }

    /**
     * Immutable inventory view. {@code version} must change whenever the
     * contents change; equal versions are trusted to mean equal contents.
     */
    public record Inventory(long version, List<Slot> slots) {
        public Inventory {
            slots = List.copyOf(Objects.requireNonNull(slots, "slots"));
        }
    }

    /** A single planned transfer of {@code count} items between slot indices. */
    public record Move(int fromSlot, int toSlot, String itemId, int count) {
    }

    /**
     * Planner answer. {@code move} is non-null only for {@link Status#MOVE}.
     * {@code wakeAtTick} is the earliest tick worth asking again (assuming no
     * inventory change wakes the hopper first).
     */
    public record Result(Status status, Move move, long wakeAtTick) {
        public boolean hasMove() {
            return status == Status.MOVE;
        }
    }

    @FunctionalInterface
    public interface ItemFilter {
        boolean allows(String itemId);

        ItemFilter ALL = itemId -> true;
    }

    /** Tunables. Defaults mirror the familiar 8-tick, one-item hopper pace. */
    public record Config(int cooldownTicks, int maxPerTransfer, int maxSleepTicks) {
        public Config {
            if (cooldownTicks < 0 || maxPerTransfer < 1 || maxSleepTicks < 1) {
                throw new IllegalArgumentException("bad config");
            }
        }

        public static Config defaults() {
            return new Config(8, 1, 64);
        }
    }

    public record Stats(long scans, long cacheHits, long movesPlanned) {
    }

    private static final class HopperState {
        long nextAttemptTick = Long.MIN_VALUE;
        long sleepUntilTick = Long.MIN_VALUE;
        int idleStreak;
        long seenSourceVersion;
        long seenDestVersion;
        int seenFilterVersion;
        boolean hasCachedNoMove;
        int destHint = -1;
    }

    private final Config config;
    private final Map<Long, HopperState> hoppers = new HashMap<>();
    private long scans;
    private long cacheHits;
    private long movesPlanned;

    public HopperTransferPlanner(Config config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public HopperTransferPlanner() {
        this(Config.defaults());
    }

    /** Plan with no item filter. */
    public Result plan(long hopperId, long nowTick, Inventory source, Inventory dest) {
        return plan(hopperId, nowTick, source, dest, ItemFilter.ALL, 0);
    }

    /**
     * Decide the next transfer for one hopper.
     *
     * @param filterVersion bump this whenever the filter's behaviour changes,
     *                      so a cached "nothing movable" answer is not reused
     *                      under a different filter
     */
    public Result plan(long hopperId, long nowTick, Inventory source, Inventory dest,
                       ItemFilter filter, int filterVersion) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(dest, "dest");
        Objects.requireNonNull(filter, "filter");
        HopperState state = hoppers.computeIfAbsent(hopperId, id -> new HopperState());

        if (nowTick < state.nextAttemptTick) {
            return new Result(Status.COOLDOWN, null, state.nextAttemptTick);
        }

        boolean versionsUnchanged = state.hasCachedNoMove
                && state.seenSourceVersion == source.version()
                && state.seenDestVersion == dest.version()
                && state.seenFilterVersion == filterVersion;
        if (versionsUnchanged) {
            // The last scan of exactly these contents found nothing, and a
            // scan is deterministic, so rescanning could only repeat it.
            // Extend the sleep instead of paying for the scan.
            cacheHits++;
            state.sleepUntilTick = Math.max(state.sleepUntilTick,
                    nowTick + backoffTicks(state.idleStreak));
            return new Result(Status.CACHED_NO_MOVE, null, state.sleepUntilTick);
        }

        scans++;
        Scan scan = scan(source, dest, filter, state.destHint);
        if (scan.move() != null) {
            state.idleStreak = 0;
            state.hasCachedNoMove = false;
            state.sleepUntilTick = Long.MIN_VALUE;
            state.nextAttemptTick = nowTick + config.cooldownTicks();
            state.destHint = scan.move().toSlot();
            movesPlanned++;
            return new Result(Status.MOVE, scan.move(), state.nextAttemptTick);
        }

        state.idleStreak++;
        state.hasCachedNoMove = true;
        state.seenSourceVersion = source.version();
        state.seenDestVersion = dest.version();
        state.seenFilterVersion = filterVersion;
        state.sleepUntilTick = nowTick + backoffTicks(state.idleStreak);
        return new Result(scan.failure(), null, state.sleepUntilTick);
    }

    /**
     * Inventory-change event for a hopper: forget any cached no-move answer
     * and idle sleep so the next {@link #plan} rescans. The post-success
     * cooldown is deliberately kept.
     */
    public void wake(long hopperId) {
        HopperState state = hoppers.get(hopperId);
        if (state != null) {
            state.hasCachedNoMove = false;
            state.idleStreak = 0;
            state.sleepUntilTick = Long.MIN_VALUE;
        }
    }

    /** Forget a hopper entirely (removed, chunk unloaded, ...). */
    public void forget(long hopperId) {
        hoppers.remove(hopperId);
    }

    public int trackedHoppers() {
        return hoppers.size();
    }

    public Stats stats() {
        return new Stats(scans, cacheHits, movesPlanned);
    }

    private int backoffTicks(int idleStreak) {
        int shift = Math.min(Math.max(idleStreak - 1, 0), 20);
        long sleep = (long) Math.max(config.cooldownTicks(), 1) << shift;
        return (int) Math.min(sleep, config.maxSleepTicks());
    }

    private record Scan(Move move, Status failure) {
    }

    private Scan scan(Inventory source, Inventory dest, ItemFilter filter, int destHint) {
        List<Slot> src = source.slots();
        int from = -1;
        boolean sawItem = false;
        for (int i = 0; i < src.size(); i++) {
            Slot slot = src.get(i);
            if (slot.isEmpty()) {
                continue;
            }
            sawItem = true;
            if (filter.allows(slot.itemId())) {
                from = i;
                break;
            }
        }
        if (from < 0) {
            return new Scan(null, sawItem ? Status.FILTERED_OUT : Status.EMPTY_SOURCE);
        }

        Slot sourceSlot = src.get(from);
        String item = sourceSlot.itemId();
        int to = pickDestination(dest.slots(), item, destHint);
        if (to < 0) {
            return new Scan(null, Status.NO_ROOM);
        }
        int count = Math.min(config.maxPerTransfer(),
                Math.min(sourceSlot.count(), dest.slots().get(to).space()));
        return new Scan(new Move(from, to, item, count), null);
    }

    private int pickDestination(List<Slot> dest, String item, int destHint) {
        // Pass 1: merge into an existing stack, hint slot first.
        int hint = (destHint >= 0 && destHint < dest.size()) ? destHint : -1;
        if (hint >= 0) {
            Slot slot = dest.get(hint);
            if (!slot.isEmpty() && slot.canAccept(item)) {
                return hint;
            }
        }
        for (int i = 0; i < dest.size(); i++) {
            Slot slot = dest.get(i);
            if (!slot.isEmpty() && slot.canAccept(item)) {
                return i;
            }
        }
        // Pass 2: first empty slot.
        for (int i = 0; i < dest.size(); i++) {
            if (dest.get(i).canAccept(item)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Apply a planned move to slot lists, returning new lists. Convenience
     * for callers (and tests) that keep inventories as plain slot lists;
     * validates that the move still matches the contents.
     */
    public static List<List<Slot>> applyMove(List<Slot> source, List<Slot> dest, Move move) {
        List<Slot> src = new ArrayList<>(source);
        List<Slot> dst = new ArrayList<>(dest);
        Slot from = src.get(move.fromSlot());
        Slot to = dst.get(move.toSlot());
        if (!move.itemId().equals(from.itemId()) || from.count() < move.count()
                || !to.canAccept(move.itemId()) || to.space() < move.count()) {
            throw new IllegalStateException("move no longer matches inventories: " + move);
        }
        int left = from.count() - move.count();
        src.set(move.fromSlot(), left == 0
                ? Slot.empty(from.capacity())
                : new Slot(from.itemId(), left, from.capacity()));
        dst.set(move.toSlot(), new Slot(move.itemId(), to.count() + move.count(), to.capacity()));
        return List.of(List.copyOf(src), List.copyOf(dst));
    }
}
