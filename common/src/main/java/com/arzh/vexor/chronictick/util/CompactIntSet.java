package com.arzh.vexor.chronictick.util;

import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.function.IntConsumer;

/**
 * A compact open-addressing set of primitive {@code int} values.
 *
 * <p>Design (clean-room, written for ChronicTick):
 * <ul>
 *   <li>One {@code int[]} table, power-of-two capacity, linear probing.
 *       No boxing, no per-entry objects, no separate occupancy array.</li>
 *   <li>{@link Integer#MIN_VALUE} is the empty-slot sentinel inside the
 *       table; that single value is tracked by a side flag so the full
 *       {@code int} range remains storable.</li>
 *   <li>Deletion uses backward-shift repair, so probe chains stay valid
 *       without tombstones and lookups never degrade after removals.</li>
 *   <li>Keys pass through an integer avalanche mix before masking, which
 *       keeps sequential ids (block states, entity ids, packed locals)
 *       from clustering into one probe run.</li>
 * </ul>
 *
 * <p>Not thread-safe. Iteration order is table order and may change after
 * any mutation. Average {@code add}/{@code contains}/{@code remove} are
 * O(1) while the load factor stays below the growth threshold.
 */
public final class CompactIntSet {

    private static final int EMPTY = Integer.MIN_VALUE;
    private static final int MIN_CAPACITY = 8;
    /** Grow when size would exceed capacity * 13 / 20 (0.65). */
    private static final int LOAD_NUM = 13;
    private static final int LOAD_DEN = 20;

    private int[] table;
    private int mask;
    private int threshold;
    private int size;
    private boolean hasSentinel;

    public CompactIntSet() {
        this(16);
    }

    /** @param expectedSize hint for the number of elements to be stored */
    public CompactIntSet(int expectedSize) {
        int capacity = capacityFor(expectedSize);
        this.table = new int[capacity];
        Arrays.fill(this.table, EMPTY);
        this.mask = capacity - 1;
        this.threshold = thresholdFor(capacity);
    }

    public static CompactIntSet of(int... values) {
        CompactIntSet set = new CompactIntSet(values.length);
        for (int value : values) {
            set.add(value);
        }
        return set;
    }

    public CompactIntSet copy() {
        CompactIntSet out = new CompactIntSet();
        out.table = table.clone();
        out.mask = mask;
        out.threshold = threshold;
        out.size = size;
        out.hasSentinel = hasSentinel;
        return out;
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    /** Current backing-table capacity; exposed for memory accounting/tests. */
    public int capacity() {
        return table.length;
    }

    public boolean contains(int value) {
        if (value == EMPTY) {
            return hasSentinel;
        }
        int slot = mix(value) & mask;
        while (true) {
            int current = table[slot];
            if (current == EMPTY) {
                return false;
            }
            if (current == value) {
                return true;
            }
            slot = (slot + 1) & mask;
        }
    }

    /** @return {@code true} if the value was not already present */
    public boolean add(int value) {
        if (value == EMPTY) {
            if (hasSentinel) {
                return false;
            }
            hasSentinel = true;
            size++;
            return true;
        }
        int slot = mix(value) & mask;
        while (true) {
            int current = table[slot];
            if (current == value) {
                return false;
            }
            if (current == EMPTY) {
                table[slot] = value;
                size++;
                if (size - (hasSentinel ? 1 : 0) > threshold) {
                    rehash(table.length << 1);
                }
                return true;
            }
            slot = (slot + 1) & mask;
        }
    }

    public int addAll(int... values) {
        int added = 0;
        for (int value : values) {
            if (add(value)) {
                added++;
            }
        }
        return added;
    }

    public int addAll(CompactIntSet other) {
        int added = 0;
        // Snapshot first so addAll(this) is well defined.
        for (int value : other.toArray()) {
            if (add(value)) {
                added++;
            }
        }
        return added;
    }

    /** @return {@code true} if the value was present and removed */
    public boolean remove(int value) {
        if (value == EMPTY) {
            if (!hasSentinel) {
                return false;
            }
            hasSentinel = false;
            size--;
            return true;
        }
        int slot = mix(value) & mask;
        while (true) {
            int current = table[slot];
            if (current == EMPTY) {
                return false;
            }
            if (current == value) {
                break;
            }
            slot = (slot + 1) & mask;
        }
        // Backward-shift: pull later entries back into the hole whenever
        // their home slot does not lie cyclically between hole and entry.
        // This keeps every remaining probe chain intact with no tombstone.
        int hole = slot;
        int cursor = (hole + 1) & mask;
        while (table[cursor] != EMPTY) {
            int home = mix(table[cursor]) & mask;
            if (!cyclicallyBetween(home, hole, cursor)) {
                table[hole] = table[cursor];
                hole = cursor;
            }
            cursor = (cursor + 1) & mask;
        }
        table[hole] = EMPTY;
        size--;
        return true;
    }

    public void clear() {
        Arrays.fill(table, EMPTY);
        size = 0;
        hasSentinel = false;
    }

    /** Grows the table up front so {@code expectedSize} fits without rehash. */
    public void ensureCapacity(int expectedSize) {
        int needed = capacityFor(expectedSize);
        if (needed > table.length) {
            rehash(needed);
        }
    }

    /** Shrinks the table to the smallest capacity that fits current size. */
    public void trimToSize() {
        int needed = capacityFor(size);
        if (needed < table.length) {
            rehash(needed);
        }
    }

    public void forEach(IntConsumer action) {
        if (hasSentinel) {
            action.accept(EMPTY);
        }
        for (int value : table) {
            if (value != EMPTY) {
                action.accept(value);
            }
        }
    }

    public int[] toArray() {
        int[] out = new int[size];
        int i = 0;
        if (hasSentinel) {
            out[i++] = EMPTY;
        }
        for (int value : table) {
            if (value != EMPTY) {
                out[i++] = value;
            }
        }
        return out;
    }

    public int[] toSortedArray() {
        int[] out = toArray();
        Arrays.sort(out);
        return out;
    }

    public IntIterator iterator() {
        return new IntIterator() {
            private int index = -1;
            private boolean sentinelPending = hasSentinel;
            private int nextValue;
            private boolean ready;

            private void advance() {
                if (ready) {
                    return;
                }
                if (sentinelPending) {
                    sentinelPending = false;
                    nextValue = EMPTY;
                    ready = true;
                    return;
                }
                while (++index < table.length) {
                    if (table[index] != EMPTY) {
                        nextValue = table[index];
                        ready = true;
                        return;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                advance();
                return ready;
            }

            @Override
            public int nextInt() {
                advance();
                if (!ready) {
                    throw new NoSuchElementException();
                }
                ready = false;
                return nextValue;
            }
        };
    }

    /** Set equality: same size and every element of {@code other} present. */
    public boolean contentEquals(CompactIntSet other) {
        if (other == null || size != other.size) {
            return false;
        }
        if (hasSentinel != other.hasSentinel) {
            return false;
        }
        for (int value : other.table) {
            if (value != EMPTY && !contains(value)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return "CompactIntSet" + Arrays.toString(toSortedArray());
    }

    public interface IntIterator {
        boolean hasNext();

        int nextInt();
    }

    // -- internals -------------------------------------------------------

    private void rehash(int newCapacity) {
        int[] old = table;
        table = new int[newCapacity];
        Arrays.fill(table, EMPTY);
        mask = newCapacity - 1;
        threshold = thresholdFor(newCapacity);
        for (int value : old) {
            if (value == EMPTY) {
                continue;
            }
            int slot = mix(value) & mask;
            while (table[slot] != EMPTY) {
                slot = (slot + 1) & mask;
            }
            table[slot] = value;
        }
    }

    private static int capacityFor(int expectedSize) {
        if (expectedSize < 0) {
            throw new IllegalArgumentException("expectedSize < 0: " + expectedSize);
        }
        int capacity = MIN_CAPACITY;
        while (thresholdFor(capacity) < expectedSize) {
            capacity <<= 1;
            if (capacity <= 0) {
                throw new IllegalArgumentException("expectedSize too large: " + expectedSize);
            }
        }
        return capacity;
    }

    private static int thresholdFor(int capacity) {
        return capacity * LOAD_NUM / LOAD_DEN;
    }

    /** True if {@code home} lies in the cyclic interval (hole, cursor]. */
    private static boolean cyclicallyBetween(int home, int hole, int cursor) {
        if (hole < cursor) {
            return home > hole && home <= cursor;
        }
        return home > hole || home <= cursor;
    }

    /** Integer avalanche mix; spreads low-entropy sequential keys evenly. */
    static int mix(int x) {
        x ^= x >>> 16;
        x *= 0x85ebca6b;
        x ^= x >>> 13;
        x *= 0xc2b2ae35;
        x ^= x >>> 16;
        return x;
    }
}
