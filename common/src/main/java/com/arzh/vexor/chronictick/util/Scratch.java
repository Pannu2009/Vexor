package com.arzh.vexor.chronictick.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reusable per-thread scratch buffers (spec sections 7.1, 7.2): hot
 * loops borrow flat arrays and a cleared-on-reset object list instead
 * of allocating temporaries every tick.
 *
 * <p>Discipline, enforced rather than hoped for:
 * <ul>
 *   <li>One instance per thread/phase. Touching it from another thread
 *       throws, so shared-mutable-scratch bugs fail loudly in testing
 *       instead of corrupting state under load.</li>
 *   <li>{@link #openScope()} returns an {@link AutoCloseable} whose
 *       close resets every length/cursor, so try-with-resources gives
 *       the finally-reset behaviour the spec requires even when the
 *       body throws.</li>
 *   <li>Buffers only ever grow; {@link #reset()} zeroes lengths and
 *       clears object references so nothing stale is retained.</li>
 * </ul>
 */
public final class Scratch {

    private final Thread owner;
    private long[] longs = new long[64];
    private int[] ints = new int[64];
    private double[] doubles = new double[64];
    private final List<Object> objects = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    private int depth;

    public Scratch() {
        this.owner = Thread.currentThread();
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException(
                    "Scratch is confined to thread " + owner.getName()
                            + " but was touched from " + Thread.currentThread().getName());
        }
    }

    /** Long buffer with at least {@code capacity} slots; contents are undefined. */
    public long[] longs(int capacity) {
        checkOwner();
        if (longs.length < capacity) {
            longs = Arrays.copyOf(longs, TickMath.nextPowerOfTwo(capacity));
        }
        return longs;
    }

    public int[] ints(int capacity) {
        checkOwner();
        if (ints.length < capacity) {
            ints = Arrays.copyOf(ints, TickMath.nextPowerOfTwo(capacity));
        }
        return ints;
    }

    public double[] doubles(int capacity) {
        checkOwner();
        if (doubles.length < capacity) {
            doubles = Arrays.copyOf(doubles, TickMath.nextPowerOfTwo(capacity));
        }
        return doubles;
    }

    /** Cleared object list for gathering references during one operation. */
    @SuppressWarnings("unchecked")
    public <T> List<T> objects() {
        checkOwner();
        return (List<T>) objects;
    }

    public StringBuilder text() {
        checkOwner();
        return text;
    }

    /** Zero every cursor and drop object references; capacity is kept. */
    public void reset() {
        checkOwner();
        objects.clear();
        text.setLength(0);
        depth = 0;
    }

    /**
     * Opens a reset-on-close scope. Scopes may nest; only the outermost
     * close performs the reset, so an inner helper cannot wipe buffers
     * its caller is still using.
     */
    public Scope openScope() {
        checkOwner();
        depth++;
        return new Scope();
    }

    public final class Scope implements AutoCloseable {
        private boolean closed;

        private Scope() {
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            checkOwner();
            if (--depth == 0) {
                objects.clear();
                text.setLength(0);
            }
        }
    }

    /**
     * Fixed-capacity ring of recent values (e.g. last N tick durations
     * for a rolling average) with no allocation after construction.
     */
    public static final class LongRing {
        private final long[] ring;
        private int head;
        private int count;

        public LongRing(int capacity) {
            if (capacity <= 0) {
                throw new IllegalArgumentException("capacity must be positive");
            }
            ring = new long[capacity];
        }

        public void push(long value) {
            ring[head] = value;
            head = (head + 1) % ring.length;
            if (count < ring.length) {
                count++;
            }
        }

        public int size() {
            return count;
        }

        public boolean isFull() {
            return count == ring.length;
        }

        /** Value {@code age} steps back: 0 is the most recent push. */
        public long get(int age) {
            if (age < 0 || age >= count) {
                throw new IndexOutOfBoundsException("age " + age + " size " + count);
            }
            return ring[(head - 1 - age + ring.length) % ring.length];
        }

        public double average() {
            if (count == 0) {
                return 0.0;
            }
            long sum = 0;
            for (int i = 0; i < count; i++) {
                sum += ring[i];
            }
            return (double) sum / count;
        }

        public long max() {
            long best = Long.MIN_VALUE;
            for (int i = 0; i < count; i++) {
                best = Math.max(best, ring[i]);
            }
            return count == 0 ? 0 : best;
        }

        public void clear() {
            head = 0;
            count = 0;
        }
    }
}
