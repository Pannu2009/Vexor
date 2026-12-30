package com.arzh.vexor.chronictick.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.PriorityQueue;

/**
 * Clean-room per-chunk scheduled-tick list with dirty-section flags.
 *
 * <p>One instance covers one chunk. It holds scheduled work (a block that
 * wants a tick at time T, a fluid that wants to flow, ...) and answers the
 * tick loop's two questions cheaply: "what is due now?" and "which vertical
 * sections changed since I last looked?".
 *
 * <p>Design choices:
 * <ul>
 *   <li><b>Dedupe by (position, kind)</b> - scheduling the same spot twice
 *       keeps the earlier due time instead of queueing duplicate work.
 *       Scheduling an earlier time than the existing entry replaces it.</li>
 *   <li><b>Heap + index, lazy deletion</b> - a priority queue ordered by
 *       (due tick, priority, insertion sequence) plus a hash index of live
 *       entries. Cancels and replacements just drop the index entry; the
 *       stale heap node is skipped when it surfaces, and the heap is rebuilt
 *       if tombstones ever outnumber live entries.</li>
 *   <li><b>Dirty sections</b> - a bitset over the chunk's vertical sections.
 *       Scheduling or explicit {@link #markDirty(int)} sets a bit;
 *       {@link #drainDirtySections()} hands the set bits to the caller
 *       (remesh, relight, save, ...) and clears them.</li>
 *   <li><b>Version counter</b> - every mutation bumps {@link #version()}, so
 *       other caches can tell "nothing changed" with one long comparison.</li>
 * </ul>
 *
 * <p>Not thread-safe; use from the tick thread or guard externally.
 */
public final class ChunkTickList {

    public enum Kind {
        BLOCK, FLUID, BLOCK_ENTITY
    }

    /** A block position. Packing uses 26/12/26 bits for x/y/z. */
    public record Pos(int x, int y, int z) {
        public long pack() {
            return pack(x, y, z);
        }

        public static long pack(int x, int y, int z) {
            return ((long) (x & 0x3FF_FFFF) << 38)
                    | ((long) (z & 0x3FF_FFFF) << 12)
                    | (y & 0xFFF);
        }

        public static Pos unpack(long packed) {
            int x = signExtend((int) (packed >>> 38), 26);
            int z = signExtend((int) ((packed >>> 12) & 0x3FF_FFFF), 26);
            int y = signExtend((int) (packed & 0xFFF), 12);
            return new Pos(x, y, z);
        }

        private static int signExtend(int value, int bits) {
            int shift = 32 - bits;
            return (value << shift) >> shift;
        }
    }

    /**
     * One scheduled tick. Lower {@code priority} runs first among entries due
     * on the same tick; {@code sequence} keeps equal entries in schedule
     * order so behaviour is deterministic.
     */
    public record Entry(long packedPos, Kind kind, long dueTick, int priority, long sequence)
            implements Comparable<Entry> {
        private static final Comparator<Entry> ORDER = Comparator
                .comparingLong(Entry::dueTick)
                .thenComparingInt(Entry::priority)
                .thenComparingLong(Entry::sequence);

        @Override
        public int compareTo(Entry other) {
            return ORDER.compare(this, other);
        }

        public Pos pos() {
            return Pos.unpack(packedPos);
        }
    }

    private record Key(long packedPos, Kind kind) {
    }

    private final int sectionCount;
    private final PriorityQueue<Entry> heap = new PriorityQueue<>();
    private final Map<Key, Entry> live = new HashMap<>();
    private final BitSet dirtySections;
    private long nextSequence;
    private long version;
    private int tombstones;

    /**
     * @param sectionCount vertical sections in the chunk (world height / 16);
     *                     dirty flags are tracked per section
     */
    public ChunkTickList(int sectionCount) {
        if (sectionCount < 1 || sectionCount > 1024) {
            throw new IllegalArgumentException("sectionCount out of range: " + sectionCount);
        }
        this.sectionCount = sectionCount;
        this.dirtySections = new BitSet(sectionCount);
    }

    /** Section index for a world Y, given the Y of section 0's floor. */
    public static int sectionIndexForY(int y, int minY) {
        return Math.floorDiv(y - minY, 16);
    }

    /**
     * Schedule work at a position. If the same (position, kind) is already
     * scheduled for an earlier or equal tick, the existing entry wins and
     * this call is a no-op.
     *
     * @return true if an entry was added or moved earlier
     */
    public boolean schedule(long packedPos, Kind kind, long dueTick, int priority, int section) {
        Objects.requireNonNull(kind, "kind");
        checkSection(section);
        Key key = new Key(packedPos, kind);
        Entry existing = live.get(key);
        if (existing != null && existing.dueTick() <= dueTick) {
            return false;
        }
        if (existing != null) {
            tombstones++; // old heap node is now stale
        }
        Entry entry = new Entry(packedPos, kind, dueTick, priority, nextSequence++);
        live.put(key, entry);
        heap.add(entry);
        dirtySections.set(section);
        version++;
        compactIfNeeded();
        return true;
    }

    /** Convenience overload taking a {@link Pos} and the chunk's minimum Y. */
    public boolean schedule(Pos pos, Kind kind, long dueTick, int priority, int minY) {
        Objects.requireNonNull(pos, "pos");
        int section = sectionIndexForY(pos.y(), minY);
        if (section < 0 || section >= sectionCount) {
            throw new IllegalArgumentException("y=" + pos.y() + " outside chunk sections");
        }
        return schedule(pos.pack(), kind, dueTick, priority, section);
    }

    /** Cancel scheduled work. Returns true if something was scheduled. */
    public boolean cancel(long packedPos, Kind kind) {
        Objects.requireNonNull(kind, "kind");
        if (live.remove(new Key(packedPos, kind)) == null) {
            return false;
        }
        tombstones++;
        version++;
        compactIfNeeded();
        return true;
    }

    public boolean isScheduled(long packedPos, Kind kind) {
        return live.containsKey(new Key(packedPos, kind));
    }

    public int size() {
        return live.size();
    }

    public boolean isEmpty() {
        return live.isEmpty();
    }

    /** Earliest due tick among live entries, or empty if none are scheduled. */
    public OptionalLong peekNextDueTick() {
        Entry head = cleanHead();
        return head == null ? OptionalLong.empty() : OptionalLong.of(head.dueTick());
    }

    /**
     * Remove and return up to {@code maxEntries} entries due at or before
     * {@code nowTick}, in (due tick, priority, schedule order) sequence.
     * A per-call cap lets the tick loop spread a backlog over several ticks
     * instead of spiking.
     */
    public List<Entry> pollDue(long nowTick, int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries < 1");
        }
        List<Entry> due = new ArrayList<>();
        while (due.size() < maxEntries) {
            Entry head = cleanHead();
            if (head == null || head.dueTick() > nowTick) {
                break;
            }
            heap.poll();
            live.remove(new Key(head.packedPos(), head.kind()));
            due.add(head);
        }
        if (!due.isEmpty()) {
            version++;
        }
        return List.copyOf(due);
    }

    /** All live entries in firing order, e.g. for saving with the chunk. */
    public List<Entry> snapshot() {
        List<Entry> entries = new ArrayList<>(live.values());
        entries.sort(null);
        return List.copyOf(entries);
    }

    /** Drop all scheduled work and dirty flags. */
    public void clear() {
        if (!live.isEmpty() || !dirtySections.isEmpty()) {
            version++;
        }
        live.clear();
        heap.clear();
        dirtySections.clear();
        tombstones = 0;
    }

    // ---- dirty sections -------------------------------------------------

    public void markDirty(int section) {
        checkSection(section);
        if (!dirtySections.get(section)) {
            dirtySections.set(section);
            version++;
        }
    }

    public boolean isDirty(int section) {
        checkSection(section);
        return dirtySections.get(section);
    }

    public boolean anyDirty() {
        return !dirtySections.isEmpty();
    }

    /** Dirty section indices in ascending order; clears the flags. */
    public int[] drainDirtySections() {
        int[] result = dirtySections.stream().toArray();
        if (result.length > 0) {
            dirtySections.clear();
            version++;
        }
        return result;
    }

    public void clearDirty() {
        if (!dirtySections.isEmpty()) {
            dirtySections.clear();
            version++;
        }
    }

    public int sectionCount() {
        return sectionCount;
    }

    /** Bumped on every mutation; equal version means nothing changed. */
    public long version() {
        return version;
    }

    // ---- internals --------------------------------------------------------

    /** Heap head with stale (cancelled/replaced) nodes discarded. */
    private Entry cleanHead() {
        Entry head;
        while ((head = heap.peek()) != null
                && live.get(new Key(head.packedPos(), head.kind())) != head) {
            heap.poll();
            if (tombstones > 0) {
                tombstones--;
            }
        }
        return head;
    }

    private void compactIfNeeded() {
        if (tombstones > 64 && tombstones > live.size()) {
            heap.clear();
            heap.addAll(live.values());
            tombstones = 0;
        }
    }

    private void checkSection(int section) {
        if (section < 0 || section >= sectionCount) {
            throw new IllegalArgumentException(
                    "section " + section + " out of 0.." + (sectionCount - 1));
        }
    }
}
