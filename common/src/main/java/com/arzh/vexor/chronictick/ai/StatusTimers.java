package com.arzh.vexor.chronictick.ai;

/**
 * Exact per-entity countdown timers (fire ticks, portal cooldown, and the
 * like) with no per-tick allocation (spec sections 5.2 and 7.2).
 *
 * <p>Semantics are deliberately plain so they cannot drift from a naive
 * implementation: a timer set to {@code n} expires on the n-th subsequent
 * {@link #tickAll()} call, never earlier or later, and setting a timer
 * replaces whatever remained. Durations are supplied by the caller; this
 * class encodes no gameplay constants of its own. When no timer is active,
 * {@link #anyActive()} is false and ticking is provably a no-op, which is
 * the only status-check skip this class offers.
 */
public final class StatusTimers {

    public static final int MAX_SLOTS = 64;

    private final int[] remaining;

    public StatusTimers(int slots) {
        if (slots <= 0 || slots > MAX_SLOTS) {
            throw new IllegalArgumentException("slots must be in 1.." + MAX_SLOTS);
        }
        this.remaining = new int[slots];
    }

    public int slots() {
        return remaining.length;
    }

    /** Sets (or replaces) a timer. Zero clears it without an expiry event. */
    public void set(int slot, int ticks) {
        checkSlot(slot);
        if (ticks < 0) {
            throw new IllegalArgumentException("ticks must be non-negative");
        }
        remaining[slot] = ticks;
    }

    public void clear(int slot) {
        checkSlot(slot);
        remaining[slot] = 0;
    }

    public void clearAll() {
        java.util.Arrays.fill(remaining, 0);
    }

    public int remaining(int slot) {
        checkSlot(slot);
        return remaining[slot];
    }

    public boolean isActive(int slot) {
        checkSlot(slot);
        return remaining[slot] > 0;
    }

    public boolean anyActive() {
        for (int value : remaining) {
            if (value > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Advances every active timer by one tick.
     *
     * @return bitmask of slots that reached zero on this tick (bit = slot)
     */
    public long tickAll() {
        long expiredMask = 0L;
        for (int slot = 0; slot < remaining.length; slot++) {
            if (remaining[slot] > 0) {
                remaining[slot]--;
                if (remaining[slot] == 0) {
                    expiredMask |= 1L << slot;
                }
            }
        }
        return expiredMask;
    }

    private void checkSlot(int slot) {
        if (slot < 0 || slot >= remaining.length) {
            throw new IndexOutOfBoundsException("slot " + slot + " of " + remaining.length);
        }
    }
}
