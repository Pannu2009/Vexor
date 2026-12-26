package com.arzh.vexor.client.render.bake;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Bounded, nearest-first queue of pending bake requests with duplicate
 * coalescing: resubmitting a section that is already queued refreshes its
 * distance and snapshot supplier and returns the existing ticket instead of
 * enqueueing a second job. When full, a new section is rejected (empty
 * result) rather than blocking the caller — the section stays on vanilla
 * rendering and may be resubmitted later.
 *
 * <p>Default capacity 1024: at ~0.5 ms per mesh across 4 workers that is
 * already ~128 ms of backlog; more capacity only queues staler work.
 */
public final class BakeQueue {

    public static final int DEFAULT_CAPACITY = 1024;

    static final class Entry {
        final SectionRef section;
        final BakeTicket ticket;
        long distanceSquared;
        long sequence;
        Supplier<SectionSnapshot> snapshotSupplier;

        Entry(SectionRef section, BakeTicket ticket, long distanceSquared,
              long sequence, Supplier<SectionSnapshot> snapshotSupplier) {
            this.section = section;
            this.ticket = ticket;
            this.distanceSquared = distanceSquared;
            this.sequence = sequence;
            this.snapshotSupplier = snapshotSupplier;
        }
    }

    private final int capacity;
    private final PriorityQueue<Entry> heap = new PriorityQueue<>(
            Comparator.comparingLong((Entry e) -> e.distanceSquared)
                    .thenComparingLong(e -> e.sequence));
    private final Map<SectionRef, Entry> bySection = new HashMap<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition();
    private long nextSequence;

    public BakeQueue() {
        this(DEFAULT_CAPACITY);
    }

    public BakeQueue(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity < 1");
        }
        this.capacity = capacity;
    }

    /**
     * Submit or coalesce a request. The snapshot supplier is only invoked
     * when a worker starts the job, so a coalesced resubmission meshes the
     * freshest data. Returns empty when the queue is full and the section
     * is not already queued.
     */
    public Optional<BakeTicket> submit(SectionRef section, long distanceSquared,
                                       Supplier<SectionSnapshot> snapshotSupplier,
                                       Consumer<BakeOutcome> listener) {
        lock.lock();
        try {
            Entry existing = bySection.get(section);
            if (existing != null) {
                // Coalesce: refresh priority + snapshot, same ticket.
                heap.remove(existing);
                existing.distanceSquared = distanceSquared;
                existing.snapshotSupplier = snapshotSupplier;
                existing.sequence = nextSequence++;
                heap.add(existing);
                existing.ticket.addListener(listener);
                return Optional.of(existing.ticket);
            }
            if (heap.size() >= capacity) {
                return Optional.empty();
            }
            BakeTicket ticket = new BakeTicket(section, listener);
            Entry entry = new Entry(section, ticket, distanceSquared,
                    nextSequence++, snapshotSupplier);
            ticket.onQueued(() -> remove(section));
            bySection.put(section, entry);
            heap.add(entry);
            notEmpty.signal();
            return Optional.of(ticket);
        } finally {
            lock.unlock();
        }
    }

    /** Remove a queued section (cancellation path). No-op if absent/running. */
    public void remove(SectionRef section) {
        lock.lock();
        try {
            Entry entry = bySection.remove(section);
            if (entry != null) {
                heap.remove(entry);
            }
        } finally {
            lock.unlock();
        }
    }

    /** Take the nearest entry, waiting up to the timeout. Null on timeout. */
    Entry poll(long timeout, TimeUnit unit) throws InterruptedException {
        lock.lock();
        try {
            long remaining = unit.toNanos(timeout);
            while (heap.isEmpty()) {
                if (remaining <= 0) {
                    return null;
                }
                remaining = notEmpty.awaitNanos(remaining);
            }
            Entry entry = heap.poll();
            bySection.remove(entry.section, entry);
            return entry;
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return heap.size();
        } finally {
            lock.unlock();
        }
    }

    public int capacity() {
        return capacity;
    }

    public boolean isQueued(SectionRef section) {
        lock.lock();
        try {
            return bySection.containsKey(section);
        } finally {
            lock.unlock();
        }
    }
}
