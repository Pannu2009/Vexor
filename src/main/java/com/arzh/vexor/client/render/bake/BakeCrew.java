package com.arzh.vexor.client.render.bake;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Fixed pool of daemon worker threads draining a {@link BakeQueue}.
 *
 * <p>Default thread count: {@code clamp(processors - 2, 1, 8)} — reserve
 * roughly one core for rendering and one for the integrated server/OS, and
 * cap at 8 because meshing is memory-bandwidth bound. A mesher throwing
 * anything (including {@link Error}) produces a
 * {@link BakeOutcome.VanillaFallback} for that section; the worker and pool
 * survive. Outcomes are delivered on worker threads (or the cancelling
 * thread for queued cancels); render-thread handoff is the caller's job.
 */
public final class BakeCrew implements AutoCloseable {

    /** Bounded join on shutdown so a stuck mesher cannot hang exit forever. */
    private static final long SHUTDOWN_JOIN_MILLIS = 2_000;

    private final BakeQueue queue;
    private final SectionMesher mesher;
    private final int threadCount;
    private final List<Thread> workers = new ArrayList<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicLong meshedCount = new AtomicLong();
    private final AtomicLong failedCount = new AtomicLong();
    private final AtomicLong cancelledCount = new AtomicLong();

    public BakeCrew(SectionMesher mesher) {
        this(new BakeQueue(), mesher, defaultThreadCount());
    }

    public BakeCrew(BakeQueue queue, SectionMesher mesher, int threadCount) {
        if (threadCount < 1) {
            throw new IllegalArgumentException("threadCount < 1");
        }
        this.queue = queue;
        this.mesher = mesher;
        this.threadCount = threadCount;
    }

    public static int defaultThreadCount() {
        int processors = Runtime.getRuntime().availableProcessors();
        return Math.max(1, Math.min(8, processors - 2));
    }

    public synchronized void start() {
        if (closed.get() || !running.compareAndSet(false, true)) {
            return;
        }
        for (int i = 0; i < threadCount; i++) {
            Thread worker = new Thread(this::workerLoop, "vexor-bake-" + i);
            worker.setDaemon(true);
            workers.add(worker);
            worker.start();
        }
    }

    /** Submit through the queue; empty result means rejected (queue full). */
    public Optional<BakeTicket> submit(SectionRef section, long distanceSquared,
                                       Supplier<SectionSnapshot> snapshotSupplier,
                                       Consumer<BakeOutcome> listener) {
        if (closed.get()) return Optional.empty();
        return queue.submit(section, distanceSquared, snapshotSupplier, listener);
    }

    public BakeQueue queue() {
        return queue;
    }

    public long meshedCount() {
        return meshedCount.get();
    }

    public long failedCount() {
        return failedCount.get();
    }

    public long cancelledCount() {
        return cancelledCount.get();
    }

    private void workerLoop() {
        while (running.get()) {
            BakeQueue.Entry entry;
            try {
                entry = queue.poll(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (entry == null) {
                continue;
            }
            runEntry(entry);
        }
    }

    private void runEntry(BakeQueue.Entry entry) {
        BakeTicket ticket = entry.ticket;
        if (!ticket.tryStart()) {
            cancelledCount.incrementAndGet();
            return; // cancelled while queued; outcome already delivered
        }
        BakeOutcome outcome;
        try {
            SectionSnapshot snapshot = entry.snapshotSupplier.get();
            BakePayload payload = mesher.mesh(new CancellableSnapshot(snapshot, ticket));
            outcome = new BakeOutcome.Meshed(entry.section, payload);
            meshedCount.incrementAndGet();
        } catch (Throwable t) {
            // Fail open: one bad section must never kill the pool or game.
            failedCount.incrementAndGet();
            outcome = new BakeOutcome.VanillaFallback(entry.section,
                    t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        if (ticket.cancellationRequested()) {
            cancelledCount.incrementAndGet();
        }
        ticket.finish(outcome);
    }

    /** Snapshot wrapper so the mesher polls this ticket's cancellation. */
    private record CancellableSnapshot(SectionSnapshot delegate, BakeTicket ticket)
            implements SectionSnapshot {
        @Override
        public SectionRef section() {
            return delegate.section();
        }

        @Override
        public int blockStateId(int localX, int localY, int localZ) {
            return delegate.blockStateId(localX, localY, localZ);
        }

        @Override
        public boolean cancellationRequested() {
            return ticket.cancellationRequested() || delegate.cancellationRequested();
        }
    }

    /**
     * Stop accepting worker loops, cancel still-queued tickets (delivering
     * Cancelled), and join workers with a bounded wait. Running jobs finish
     * or are discarded via their tickets; daemon threads never block exit.
     */
    @Override
    public synchronized void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        running.set(false);
        // Drain queued entries so their listeners get a Cancelled outcome.
        try {
            BakeQueue.Entry entry;
            while ((entry = queue.poll(0, TimeUnit.MILLISECONDS)) != null) {
                try { entry.ticket.cancel(); } catch (Throwable ignored) {}
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        long deadline = System.currentTimeMillis() + SHUTDOWN_JOIN_MILLIS;
        for (Thread worker : workers) {
            long wait = deadline - System.currentTimeMillis();
            if (wait <= 0) {
                break;
            }
            try {
                worker.join(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        workers.clear();
    }
}
