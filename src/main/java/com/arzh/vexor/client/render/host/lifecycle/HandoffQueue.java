package com.arzh.vexor.client.render.host.lifecycle;

import com.arzh.vexor.client.render.bake.BakeOutcome;
import com.arzh.vexor.client.render.bake.SectionRef;
import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Worker-thread to render-thread handoff for bake outcomes.
 *
 * <p>Bake workers {@link #offer} outcomes; only the render thread calls
 * {@link #pollFrame}, so all vault uploads / GL work stay on one thread.
 * The queue is bounded: {@code offer} never blocks a worker, and a full
 * queue rejects (returns false, counted) — that section simply stays on
 * vanilla rendering and can be re-baked later, rather than workers
 * piling up unbounded stale results.
 *
 * <p>Each frame's drain is budgeted both by count and by wall time so a
 * burst of finished bakes cannot hitch a frame. The budget counts
 * <em>examined</em> entries, including stale ones dropped by the
 * generation check — otherwise a flood of stale outcomes could blow the
 * frame budget while delivering nothing.
 *
 * <p>Staleness: each entry carries the generation token captured at bake
 * submission (see {@link InvalidationTracker#generationOf}). On drain,
 * the {@link GenerationCheck} hook decides whether the outcome is still
 * current; stale outcomes are dropped and counted, never delivered.
 */
public final class HandoffQueue {

    /**
     * Default backlog bound. At a typical per-frame drain of a few dozen
     * outcomes this is already many frames of queued work; more capacity
     * would only hold staler results.
     */
    public static final int DEFAULT_CAPACITY = 512;

    /** Token meaning "no generation captured; deliver unchecked". */
    public static final long UNCHECKED_GENERATION = -1L;

    /** Hook: is this section's captured generation still current? */
    @FunctionalInterface
    public interface GenerationCheck {
        boolean isCurrent(SectionAddress section, long generationToken);
    }

    /** What one {@link #pollFrame} call did. */
    public record FrameResult(int delivered, int staleDropped,
                              int remaining, boolean budgetExhausted) {
    }

    private record Entry(BakeOutcome outcome, SectionAddress section,
                         long generationToken, long sequence) {
    }

    private final ArrayBlockingQueue<Entry> queue;
    private final GenerationCheck generationCheck; // nullable: no checking
    private final LongSupplier nanoClock;
    private final AtomicLong nextSequence = new AtomicLong();
    private final AtomicLong rejectedFull = new AtomicLong();
    private final AtomicLong staleDroppedTotal = new AtomicLong();
    private final AtomicLong deliveredTotal = new AtomicLong();

    /** Unchecked queue (no stale dropping) with default capacity. */
    public HandoffQueue() {
        this(DEFAULT_CAPACITY, null, System::nanoTime);
    }

    /** Queue whose stale check is {@code tracker::isCurrent}. */
    public HandoffQueue(InvalidationTracker tracker) {
        this(DEFAULT_CAPACITY,
                Objects.requireNonNull(tracker, "tracker")::isCurrent,
                System::nanoTime);
    }

    public HandoffQueue(int capacity, GenerationCheck generationCheck) {
        this(capacity, generationCheck, System::nanoTime);
    }

    /** Full constructor with injectable clock, for tests. */
    public HandoffQueue(int capacity, GenerationCheck generationCheck,
                        LongSupplier nanoClock) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity < 1");
        }
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.generationCheck = generationCheck;
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
    }

    /**
     * Enqueue an outcome from a worker thread. Never blocks.
     *
     * @param generationToken token captured at bake submission, or
     *                        {@link #UNCHECKED_GENERATION}
     * @return false if the queue is full (outcome rejected, counted)
     */
    public boolean offer(BakeOutcome outcome, long generationToken) {
        Objects.requireNonNull(outcome, "outcome");
        SectionRef ref = outcome.section();
        Entry entry = new Entry(outcome,
                new SectionAddress(ref.x(), ref.y(), ref.z()),
                generationToken, nextSequence.getAndIncrement());
        boolean accepted = queue.offer(entry);
        if (!accepted) {
            rejectedFull.incrementAndGet();
        }
        return accepted;
    }

    /** Count-budgeted drain; see {@link #pollFrame(int, long, Consumer)}. */
    public FrameResult pollFrame(int maxOutcomes, Consumer<BakeOutcome> handler) {
        return pollFrame(maxOutcomes, Long.MAX_VALUE, handler);
    }

    /**
     * Drain on the render thread within a per-frame budget.
     *
     * @param maxOutcomes maximum entries examined this frame (delivered
     *                    plus stale-dropped); must be &gt;= 0
     * @param maxNanos    time budget; checked before each entry, so a
     *                    slow handler stops the drain at the next entry.
     *                    {@code Long.MAX_VALUE} means no time budget.
     * @param handler     receives each current outcome, FIFO. If it
     *                    throws, the exception propagates, that entry is
     *                    consumed, and the rest stay queued.
     */
    public FrameResult pollFrame(int maxOutcomes, long maxNanos,
                                 Consumer<BakeOutcome> handler) {
        Objects.requireNonNull(handler, "handler");
        if (maxOutcomes < 0) {
            throw new IllegalArgumentException("maxOutcomes < 0");
        }
        if (maxNanos < 0) {
            throw new IllegalArgumentException("maxNanos < 0");
        }
        long deadline = maxNanos == Long.MAX_VALUE
                ? Long.MAX_VALUE
                : nanoClock.getAsLong() + maxNanos;
        int examined = 0;
        int delivered = 0;
        int stale = 0;
        boolean budgetExhausted = false;
        while (examined < maxOutcomes) {
            if (nanoClock.getAsLong() >= deadline) {
                budgetExhausted = !queue.isEmpty();
                break;
            }
            Entry entry = queue.poll();
            if (entry == null) {
                break;
            }
            examined++;
            if (isStale(entry)) {
                stale++;
                staleDroppedTotal.incrementAndGet();
                continue;
            }
            handler.accept(entry.outcome());
            delivered++;
            deliveredTotal.incrementAndGet();
        }
        if (examined >= maxOutcomes && !queue.isEmpty()) {
            budgetExhausted = true;
        }
        return new FrameResult(delivered, stale, queue.size(), budgetExhausted);
    }

    private boolean isStale(Entry entry) {
        return generationCheck != null
                && entry.generationToken() != UNCHECKED_GENERATION
                && !generationCheck.isCurrent(entry.section(), entry.generationToken());
    }

    /** Drop everything queued (dimension change / ownership loss). */
    public int clear() {
        int dropped = queue.size();
        queue.clear();
        return dropped;
    }

    public int size() {
        return queue.size();
    }

    public int capacity() {
        return queue.remainingCapacity() + queue.size();
    }

    public long rejectedFullCount() {
        return rejectedFull.get();
    }

    public long staleDroppedTotal() {
        return staleDroppedTotal.get();
    }

    public long deliveredTotal() {
        return deliveredTotal.get();
    }
}
