package com.arzh.vexor.logic;

import java.util.Objects;

/**
 * Bounded FIFO ring, power-of-two capacity for mask indexing. Overflow
 * policy is the caller's explicit choice at construction: reject new, or
 * overwrite oldest. Never grows silently — bounded memory is the point.
 */
public final class RingQueue<T> {
    public enum Overflow { REJECT_NEW, OVERWRITE_OLDEST }

    private final Object[] slots;
    private final int mask;
    private final Overflow overflow;
    private int head;
    private int size;

    public RingQueue(int capacityPowerOfTwo, Overflow overflow) {
        if (capacityPowerOfTwo <= 0 || (capacityPowerOfTwo & (capacityPowerOfTwo - 1)) != 0) {
            throw new IllegalArgumentException("capacity must be a positive power of two");
        }
        this.slots = new Object[capacityPowerOfTwo];
        this.mask = capacityPowerOfTwo - 1;
        this.overflow = Objects.requireNonNull(overflow, "overflow");
    }

    public int capacity() { return slots.length; }
    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }

    /** False only under REJECT_NEW when full. */
    public boolean offer(T value) {
        Objects.requireNonNull(value, "value");
        if (size == slots.length) {
            if (overflow == Overflow.REJECT_NEW) return false;
            head = (head + 1) & mask; // drop oldest
            size--;
        }
        slots[(head + size) & mask] = value;
        size++;
        return true;
    }

    @SuppressWarnings("unchecked")
    public T poll() {
        if (size == 0) return null;
        T value = (T) slots[head];
        slots[head] = null;
        head = (head + 1) & mask;
        size--;
        return value;
    }

    @SuppressWarnings("unchecked")
    public T peek() {
        return size == 0 ? null : (T) slots[head];
    }
}
