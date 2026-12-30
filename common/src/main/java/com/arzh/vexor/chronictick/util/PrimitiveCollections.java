package com.arzh.vexor.chronictick.util;

import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;

/**
 * Allocation-light primitive collections for tick hot paths (spec
 * section 7.1): packed positions and ids live in flat arrays instead of
 * boxed objects, and iteration is index/callback based so no iterator
 * object is allocated.
 *
 * <p>Contracts kept deliberately close to the JDK collections they
 * replace: lists preserve insertion order, {@code forEach} fails fast
 * with {@link java.util.ConcurrentModificationException} if the
 * collection is structurally modified during the callback, and hash
 * structures grow by rehashing rather than degrading. None of these
 * types is thread-safe; each instance belongs to one thread/phase
 * (spec section 7.2).
 */
public final class PrimitiveCollections {

    private PrimitiveCollections() {
    }

    // =====================================================================
    // LongList
    // =====================================================================

    public static final class LongList {
        private long[] data;
        private int size;
        private int modCount;

        public LongList() {
            this(16);
        }

        public LongList(int initialCapacity) {
            data = new long[Math.max(1, initialCapacity)];
        }

        public int size() {
            return size;
        }

        public boolean isEmpty() {
            return size == 0;
        }

        public void add(long value) {
            ensureCapacity(size + 1);
            data[size++] = value;
            modCount++;
        }

        public long get(int index) {
            checkIndex(index);
            return data[index];
        }

        public long set(int index, long value) {
            checkIndex(index);
            long previous = data[index];
            data[index] = value;
            return previous;
        }

        /** Ordered removal: later elements shift down, order is preserved. */
        public long removeAt(int index) {
            checkIndex(index);
            long removed = data[index];
            int moved = size - index - 1;
            if (moved > 0) {
                System.arraycopy(data, index + 1, data, index, moved);
            }
            size--;
            modCount++;
            return removed;
        }

        /** O(1) removal that swaps the last element in; order is NOT preserved. */
        public long removeAtSwap(int index) {
            checkIndex(index);
            long removed = data[index];
            data[index] = data[--size];
            modCount++;
            return removed;
        }

        public boolean removeValue(long value) {
            int index = indexOf(value);
            if (index < 0) {
                return false;
            }
            removeAt(index);
            return true;
        }

        public int indexOf(long value) {
            for (int i = 0; i < size; i++) {
                if (data[i] == value) {
                    return i;
                }
            }
            return -1;
        }

        public boolean contains(long value) {
            return indexOf(value) >= 0;
        }

        public void clear() {
            size = 0;
            modCount++;
        }

        public void sort() {
            Arrays.sort(data, 0, size);
            modCount++;
        }

        public long[] toArray() {
            return Arrays.copyOf(data, size);
        }

        /** Allocation-free iteration; fails fast on structural modification. */
        public void forEach(LongConsumer action) {
            int expectedMod = modCount;
            for (int i = 0; i < size; i++) {
                if (modCount != expectedMod) {
                    throw new java.util.ConcurrentModificationException();
                }
                action.accept(data[i]);
            }
        }

        private void ensureCapacity(int needed) {
            if (needed > data.length) {
                data = Arrays.copyOf(data, Math.max(needed, data.length * 2));
            }
        }

        private void checkIndex(int index) {
            if (index < 0 || index >= size) {
                throw new IndexOutOfBoundsException("index " + index + " size " + size);
            }
        }
    }

    // =====================================================================
    // IntList
    // =====================================================================

    public static final class IntList {
        private int[] data;
        private int size;
        private int modCount;

        public IntList() {
            this(16);
        }

        public IntList(int initialCapacity) {
            data = new int[Math.max(1, initialCapacity)];
        }

        public int size() {
            return size;
        }

        public boolean isEmpty() {
            return size == 0;
        }

        public void add(int value) {
            if (size == data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            data[size++] = value;
            modCount++;
        }

        public int get(int index) {
            if (index < 0 || index >= size) {
                throw new IndexOutOfBoundsException("index " + index + " size " + size);
            }
            return data[index];
        }

        public int removeAtSwap(int index) {
            int removed = get(index);
            data[index] = data[--size];
            modCount++;
            return removed;
        }

        public boolean contains(int value) {
            for (int i = 0; i < size; i++) {
                if (data[i] == value) {
                    return true;
                }
            }
            return false;
        }

        public void clear() {
            size = 0;
            modCount++;
        }

        public void sort() {
            Arrays.sort(data, 0, size);
            modCount++;
        }

        public int[] toArray() {
            return Arrays.copyOf(data, size);
        }

        public void forEach(IntConsumer action) {
            int expectedMod = modCount;
            for (int i = 0; i < size; i++) {
                if (modCount != expectedMod) {
                    throw new java.util.ConcurrentModificationException();
                }
                action.accept(data[i]);
            }
        }
    }

    // =====================================================================
    // Open-addressing hash core shared by LongSet / LongToIntMap
    // =====================================================================

    private static final byte SLOT_EMPTY = 0;
    private static final byte SLOT_USED = 1;
    private static final byte SLOT_TOMBSTONE = 2;

    private abstract static class LongHashCore {
        long[] keys;
        byte[] states;
        int size;
        int usedSlots; // live + tombstones; drives rehashing

        LongHashCore(int initialCapacity) {
            int capacity = TickMath.nextPowerOfTwo(Math.max(8, initialCapacity));
            keys = new long[capacity];
            states = new byte[capacity];
        }

        /** Slot of {@code key}, or -1 when absent. */
        int findSlot(long key) {
            int mask = keys.length - 1;
            int slot = TickMath.bucketFor(key, keys.length);
            while (true) {
                byte state = states[slot];
                if (state == SLOT_EMPTY) {
                    return -1;
                }
                if (state == SLOT_USED && keys[slot] == key) {
                    return slot;
                }
                slot = (slot + 1) & mask;
            }
        }

        /** Slot to insert into (reusing the first tombstone seen), key assumed absent. */
        int insertionSlot(long key) {
            int mask = keys.length - 1;
            int slot = TickMath.bucketFor(key, keys.length);
            int firstTombstone = -1;
            while (true) {
                byte state = states[slot];
                if (state == SLOT_EMPTY) {
                    return firstTombstone >= 0 ? firstTombstone : slot;
                }
                if (state == SLOT_TOMBSTONE && firstTombstone < 0) {
                    firstTombstone = slot;
                }
                slot = (slot + 1) & mask;
            }
        }

        boolean needsGrow() {
            return usedSlots + 1 > keys.length * 7 / 10;
        }

        abstract void rehash(int newCapacity);

        void growIfNeeded() {
            if (needsGrow()) {
                // Double only when genuinely filling; a tombstone-heavy
                // table just rehashes at the same size to clear them.
                int target = size + 1 > keys.length / 2 ? keys.length * 2 : keys.length;
                rehash(target);
            }
        }
    }

    // =====================================================================
    // LongSet
    // =====================================================================

    /** Open-addressing set of longs; every long value is a valid member. */
    public static final class LongSet extends LongHashCore {

        public LongSet() {
            super(16);
        }

        public LongSet(int initialCapacity) {
            super(initialCapacity);
        }

        public int size() {
            return size;
        }

        public boolean isEmpty() {
            return size == 0;
        }

        public boolean contains(long value) {
            return findSlot(value) >= 0;
        }

        /** Returns true when the value was newly added. */
        public boolean add(long value) {
            if (findSlot(value) >= 0) {
                return false;
            }
            growIfNeeded();
            int slot = insertionSlot(value);
            if (states[slot] == SLOT_EMPTY) {
                usedSlots++;
            }
            states[slot] = SLOT_USED;
            keys[slot] = value;
            size++;
            return true;
        }

        public boolean remove(long value) {
            int slot = findSlot(value);
            if (slot < 0) {
                return false;
            }
            states[slot] = SLOT_TOMBSTONE;
            size--;
            return true;
        }

        public void clear() {
            Arrays.fill(states, SLOT_EMPTY);
            size = 0;
            usedSlots = 0;
        }

        /** Visits members in table order (not insertion order). */
        public void forEach(LongConsumer action) {
            for (int i = 0; i < keys.length; i++) {
                if (states[i] == SLOT_USED) {
                    action.accept(keys[i]);
                }
            }
        }

        public long[] toArray() {
            long[] out = new long[size];
            int index = 0;
            for (int i = 0; i < keys.length; i++) {
                if (states[i] == SLOT_USED) {
                    out[index++] = keys[i];
                }
            }
            return out;
        }

        @Override
        void rehash(int newCapacity) {
            long[] oldKeys = keys;
            byte[] oldStates = states;
            keys = new long[newCapacity];
            states = new byte[newCapacity];
            usedSlots = 0;
            for (int i = 0; i < oldKeys.length; i++) {
                if (oldStates[i] == SLOT_USED) {
                    int slot = insertionSlot(oldKeys[i]);
                    states[slot] = SLOT_USED;
                    keys[slot] = oldKeys[i];
                    usedSlots++;
                }
            }
        }
    }

    // =====================================================================
    // LongToIntMap
    // =====================================================================

    /** Open-addressing long-to-int map; built for counters keyed by packed position. */
    public static final class LongToIntMap extends LongHashCore {
        private int[] values;

        public LongToIntMap() {
            super(16);
            values = new int[keys.length];
        }

        public int size() {
            return size;
        }

        public boolean isEmpty() {
            return size == 0;
        }

        public boolean containsKey(long key) {
            return findSlot(key) >= 0;
        }

        public int getOrDefault(long key, int fallback) {
            int slot = findSlot(key);
            return slot >= 0 ? values[slot] : fallback;
        }

        public int get(long key) {
            int slot = findSlot(key);
            if (slot < 0) {
                throw new NoSuchElementException("no mapping for key " + key);
            }
            return values[slot];
        }

        /** Inserts or replaces; returns the previous value or {@code fallbackIfAbsent}. */
        public int put(long key, int value, int fallbackIfAbsent) {
            int existing = findSlot(key);
            if (existing >= 0) {
                int previous = values[existing];
                values[existing] = value;
                return previous;
            }
            growIfNeeded();
            int slot = insertionSlot(key);
            if (states[slot] == SLOT_EMPTY) {
                usedSlots++;
            }
            states[slot] = SLOT_USED;
            keys[slot] = key;
            values[slot] = value;
            size++;
            return fallbackIfAbsent;
        }

        public void put(long key, int value) {
            put(key, value, 0);
        }

        /** Adds {@code delta} to the counter at {@code key} (starting from 0); returns the new total. */
        public int addTo(long key, int delta) {
            int slot = findSlot(key);
            if (slot >= 0) {
                values[slot] += delta;
                return values[slot];
            }
            put(key, delta);
            return delta;
        }

        public boolean remove(long key) {
            int slot = findSlot(key);
            if (slot < 0) {
                return false;
            }
            states[slot] = SLOT_TOMBSTONE;
            size--;
            return true;
        }

        public void clear() {
            Arrays.fill(states, SLOT_EMPTY);
            size = 0;
            usedSlots = 0;
        }

        public interface EntryConsumer {
            void accept(long key, int value);
        }

        public void forEach(EntryConsumer action) {
            for (int i = 0; i < keys.length; i++) {
                if (states[i] == SLOT_USED) {
                    action.accept(keys[i], values[i]);
                }
            }
        }

        @Override
        void rehash(int newCapacity) {
            long[] oldKeys = keys;
            byte[] oldStates = states;
            int[] oldValues = values;
            keys = new long[newCapacity];
            states = new byte[newCapacity];
            values = new int[newCapacity];
            usedSlots = 0;
            for (int i = 0; i < oldKeys.length; i++) {
                if (oldStates[i] == SLOT_USED) {
                    int slot = insertionSlot(oldKeys[i]);
                    states[slot] = SLOT_USED;
                    keys[slot] = oldKeys[i];
                    values[slot] = oldValues[i];
                    usedSlots++;
                }
            }
        }
    }
}
