package com.arzh.vexor.chronictick.ai;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Reusable primitive scratch space for query results, so hot paths do not
 * allocate a fresh list per call (spec sections 7.1-7.2).
 *
 * <p>Discipline enforced here rather than left to convention:
 * <ul>
 *   <li>One owner thread: first use binds the buffer, use from another
 *       thread throws instead of silently corrupting results.</li>
 *   <li>No re-entrancy: {@link #withScratch(Consumer)} while already inside
 *       a {@code withScratch} call throws, so a callback cannot clobber the
 *       outer query's results.</li>
 *   <li>The buffer is cleared before and after every {@code withScratch}
 *       call, including when the callback throws, so stale ids never leak
 *       into the next query.</li>
 * </ul>
 */
public final class ScratchBuffer {

    private long[] values;
    private int size;
    private boolean inUse;
    private Thread owner;

    public ScratchBuffer(int initialCapacity) {
        if (initialCapacity < 0) {
            throw new IllegalArgumentException("initialCapacity must be non-negative");
        }
        this.values = new long[Math.max(initialCapacity, 1)];
    }

    public void add(long value) {
        checkOwner();
        if (size == values.length) {
            long[] grown = new long[values.length * 2];
            System.arraycopy(values, 0, grown, 0, size);
            values = grown;
        }
        values[size++] = value;
    }

    public long get(int index) {
        checkOwner();
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index " + index + " of " + size);
        }
        return values[index];
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public int capacity() {
        return values.length;
    }

    public void clear() {
        size = 0;
    }

    /** Copies the current contents; the only allocating operation, on request. */
    public long[] toArray() {
        checkOwner();
        long[] copy = new long[size];
        System.arraycopy(values, 0, copy, 0, size);
        return copy;
    }

    public void withScratch(Consumer<ScratchBuffer> work) {
        Objects.requireNonNull(work, "work");
        checkOwner();
        if (inUse) {
            throw new IllegalStateException("scratch buffer is already in use (re-entrant call)");
        }
        inUse = true;
        clear();
        try {
            work.accept(this);
        } finally {
            clear();
            inUse = false;
        }
    }

    private void checkOwner() {
        Thread current = Thread.currentThread();
        if (owner == null) {
            owner = current;
        } else if (owner != current) {
            throw new IllegalStateException("scratch buffer used from a thread that does not own it");
        }
    }
}
