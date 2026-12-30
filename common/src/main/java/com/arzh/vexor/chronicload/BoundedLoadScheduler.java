package com.arzh.vexor.chronicload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * Bounded, deduplicating load scheduler (ChronicLoad core).
 *
 * <p>Own-code, pure Java, no Minecraft/host dependencies. Work is executed
 * deterministically by {@link #pump(int)} / {@link #runNextBatch()} on the
 * caller's thread, so a host can bound how much loading (and therefore how
 * much temporary allocation) happens per tick/phase. A host that wants
 * worker threads can pump from its own bounded pool; the queue bound,
 * dedup and cancellation rules stay the same.
 *
 * <ul>
 *   <li><b>Bounded:</b> at most {@code capacity} requests wait in queue;
 *       further distinct submissions are rejected with
 *       {@link LoadRejectedException} instead of growing without limit.</li>
 *   <li><b>Dedup:</b> submitting a key that is already queued/running (or
 *       done) returns the same {@link LoadHandle}; the loader runs once.
 *       Failed/cancelled keys may be resubmitted.</li>
 *   <li><b>Cancellation:</b> a queued request can be cancelled before it
 *       runs; running/done requests are never cancelled out from under a
 *       caller.</li>
 *   <li><b>Batching:</b> {@link #runNextBatch()} runs at most
 *       {@code batchSize} requests, then stops — a memory checkpoint
 *       between batches.</li>
 *   <li><b>Scratch release:</b> the dedup index is loading scratch, not
 *       storage. Failed/cancelled handles (with their throwables) are
 *       dropped automatically once the queue empties, and
 *       {@link #onLoadComplete()} drops every terminal handle after a
 *       load/reload phase so finished work does not sit in RAM for the
 *       rest of the session. Queued/running work is never dropped, and
 *       handles a caller still holds keep their value/error — only the
 *       scheduler's own references go. No {@code System.gc}.</li>
 * </ul>
 * Not thread-safe by design: confine to one owner thread (or synchronise
 * externally), matching a game main/loading thread.
 */
public final class BoundedLoadScheduler<K, V> {

    public record Stats(long submitted, long deduplicated, long rejected,
                        long completed, long failed, long cancelled,
                        long batches, int queued, int peakQueued) {}

    /**
     * What one scratch release dropped from the dedup index.
     * {@code retainedLive} counts queued/running handles kept (plus done
     * handles, for {@link #releaseScratch()}).
     */
    public record ScratchRelease(int completedDropped, int failedDropped,
                                 int cancelledDropped, int retainedLive) {
        public int totalDropped() {
            return completedDropped + failedDropped + cancelledDropped;
        }
    }

    private record Task<K, V>(LoadHandle<K, V> handle, Callable<V> loader) {}

    private final int capacity;
    private final int batchSize;
    // Non-final: a scratch release swaps in fresh, small backing storage
    // (ArrayDeque/LinkedHashMap never shrink their grown arrays/tables).
    private Deque<Task<K, V>> queue = new ArrayDeque<>();
    private Map<K, LoadHandle<K, V>> byKey = new LinkedHashMap<>();

    private long submitted, deduplicated, rejected, completed, failed, cancelled, batches;
    private int peakQueued;
    /** Failed/cancelled handles still in {@link #byKey}; >0 arms the
     *  automatic scratch release when the queue next empties. */
    private int terminalScratch;

    /**
     * Background budget fraction set by ChronicBrain (CPU defer lane).
     * Volatile hand-off: the brain's sampler thread writes it, the
     * owner thread reads it in {@link #pump(int)}. 1 = untouched,
     * 0 = deferred (queue retained, nothing dropped).
     */
    private volatile double pumpBudgetFraction = 1.0;

    public BoundedLoadScheduler(int capacity, int batchSize) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be > 0");
        if (batchSize <= 0) throw new IllegalArgumentException("batchSize must be > 0");
        this.capacity = capacity;
        this.batchSize = batchSize;
    }

    public int capacity() { return capacity; }
    public int batchSize() { return batchSize; }
    public int queued() { return queue.size(); }

    /** Handles the dedup index currently retains (live + terminal). */
    public int trackedHandles() { return byKey.size(); }

    /** ChronicBrain CPU-defer hand-off; safe from any thread. */
    public void setPumpBudgetFraction(double fraction) {
        pumpBudgetFraction = Double.isNaN(fraction)
                ? 1.0 : Math.max(0.0, Math.min(1.0, fraction));
    }

    public double pumpBudgetFraction() { return pumpBudgetFraction; }

    /**
     * Reorder queued work (e.g. nearest chunk key first under a
     * backlog). Owner thread only, like the rest of this class.
     * Stable: equal keys keep arrival order. Nothing is dropped.
     */
    public void prioritizeQueued(Comparator<? super K> order) {
        Objects.requireNonNull(order, "order");
        if (queue.size() < 2) return;
        List<Task<K, V>> sorted = new ArrayList<>(queue);
        sorted.sort((a, b) -> order.compare(a.handle().key(), b.handle().key()));
        queue.clear();
        queue.addAll(sorted);
    }

    /**
     * Queue {@code loader} for {@code key}, or return the existing handle
     * if that key is already queued/running/done.
     *
     * @throws LoadRejectedException if the bounded queue is full
     */
    public LoadHandle<K, V> submit(K key, Callable<V> loader) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(loader, "loader");
        submitted++;
        LoadHandle<K, V> existing = byKey.get(key);
        if (existing != null && existing.state() != LoadState.FAILED
                && existing.state() != LoadState.CANCELLED) {
            deduplicated++;
            return existing;
        }
        if (queue.size() >= capacity) {
            rejected++;
            throw new LoadRejectedException(
                    "ChronicLoad queue full (" + capacity + "), retry later: " + key);
        }
        // Replacing a failed/cancelled entry: its scratch leaves with it.
        if (existing != null) terminalScratch--;
        LoadHandle<K, V> handle = new LoadHandle<>(key);
        byKey.put(key, handle);
        queue.addLast(new Task<>(handle, loader));
        peakQueued = Math.max(peakQueued, queue.size());
        return handle;
    }

    /** Submit many at once; dedup applies within the batch and vs the queue. */
    public List<LoadHandle<K, V>> submitBatch(Map<K, Callable<V>> loaders) {
        Objects.requireNonNull(loaders, "loaders");
        List<LoadHandle<K, V>> out = new ArrayList<>(loaders.size());
        for (Map.Entry<K, Callable<V>> e : loaders.entrySet()) {
            out.add(submit(e.getKey(), e.getValue()));
        }
        return out;
    }

    /**
     * Cancel a queued request. Returns false if the key is unknown or
     * already running/done/failed — required work in flight is not dropped.
     */
    public boolean cancel(K key) {
        LoadHandle<K, V> handle = byKey.get(key);
        if (handle == null || handle.state() != LoadState.QUEUED) return false;
        queue.removeIf(t -> t.handle() == handle);
        handle.markCancelled();
        cancelled++;
        terminalScratch++;
        return true;
    }

    /** Cancel every queued request (e.g. reload superseded). Returns count. */
    public int cancelAllQueued() {
        int n = 0;
        for (Task<K, V> t : queue) {
            t.handle().markCancelled();
            n++;
        }
        // Swap, don't just clear: drop the grown backing array too.
        queue = new ArrayDeque<>();
        cancelled += n;
        terminalScratch += n;
        return n;
    }

    /** Forget a terminal handle so the key can load fresh. Queued/running kept. */
    public boolean forget(K key) {
        LoadHandle<K, V> h = byKey.get(key);
        if (h == null || !h.state().isTerminal()) return false;
        byKey.remove(key);
        if (h.state() != LoadState.DONE) terminalScratch--;
        return true;
    }

    /**
     * Drop failed/cancelled handles from the dedup index and shrink its
     * backing storage. Semantics-preserving at any time: {@link #submit}
     * already treats those keys as absent, so nothing observable changes
     * except RAM (a retained failure also pins its throwable and stack
     * trace). Done handles stay, so dedup still serves their values.
     * Also runs automatically when a pump empties the queue with such
     * scratch pending. Owner thread only, like the rest of this class.
     */
    public ScratchRelease releaseScratch() { return release(false); }

    /**
     * Post-load/reload cleanup: drop <em>every</em> terminal handle,
     * done included, and shrink backing storage, so a finished phase's
     * dedup index does not sit in RAM until the next one. Queued/running
     * work is retained untouched. This ends dedup for completed keys —
     * resubmitting one loads it fresh, which is the reload semantics a
     * new phase wants; a caller still holding the old handle keeps its
     * value, so no authoritative data is deleted. Idempotent and safe
     * to call on an idle scheduler. Owner thread only.
     */
    public ScratchRelease onLoadComplete() { return release(true); }

    private ScratchRelease release(boolean dropCompleted) {
        int done = 0, failedDropped = 0, cancelledDropped = 0;
        Map<K, LoadHandle<K, V>> kept = new LinkedHashMap<>();
        for (Map.Entry<K, LoadHandle<K, V>> e : byKey.entrySet()) {
            switch (e.getValue().state()) {
                case FAILED -> failedDropped++;
                case CANCELLED -> cancelledDropped++;
                case DONE -> {
                    if (dropCompleted) done++;
                    else kept.put(e.getKey(), e.getValue());
                }
                case QUEUED, RUNNING -> kept.put(e.getKey(), e.getValue());
            }
        }
        // Fresh map either way: its table is sized to the survivors,
        // not to the phase's peak. Same for an empty queue's array.
        byKey = kept;
        if (queue.isEmpty()) queue = new ArrayDeque<>();
        terminalScratch = 0;
        return new ScratchRelease(done, failedDropped, cancelledDropped,
                kept.size());
    }

    /**
     * Run at most {@code maxTasks} queued loaders, FIFO. A loader failure
     * is captured on its handle (FAILED) and never aborts the pump, so one
     * bad resource cannot stall the phase. Returns tasks executed.
     */
    public int pump(int maxTasks) {
        if (maxTasks <= 0) throw new IllegalArgumentException("maxTasks must be > 0");
        // CPU defer: scale this pump by the brain's budget fraction.
        // Fraction 0 defers everything; queued work is retained.
        int allowed = pumpBudgetFraction == 0.0 ? 0
                : Math.max(1, (int) Math.floor(maxTasks * pumpBudgetFraction));
        int ran = 0;
        while (ran < allowed && !queue.isEmpty()) {
            Task<K, V> task = queue.pollFirst();
            if (task.handle().state() != LoadState.QUEUED) continue; // cancelled
            task.handle().markRunning();
            try {
                task.handle().markDone(task.loader().call());
                completed++;
            } catch (Throwable t) {
                task.handle().markFailed(t);
                failed++;
                terminalScratch++;
            }
            ran++;
        }
        // Loading finished with failure/cancel scratch pending: throw
        // it away now instead of letting it sit until the next phase.
        // Gated on terminalScratch so an idle pump never scans the index.
        if (queue.isEmpty() && terminalScratch > 0) releaseScratch();
        return ran;
    }

    /** Run one bounded batch (at most {@code batchSize}); checkpoint after. */
    public int runNextBatch() {
        if (queue.isEmpty()) return 0;
        batches++;
        return pump(batchSize);
    }

    /**
     * Run batches until the queue drains or the pump budget defers
     * the rest. Returns total tasks executed. Never spins on a
     * zero budget.
     */
    public int drain() {
        int total = 0;
        while (!queue.isEmpty()) {
            int ran = runNextBatch();
            if (ran == 0) break;
            total += ran;
        }
        return total;
    }

    public Stats stats() {
        return new Stats(submitted, deduplicated, rejected, completed,
                failed, cancelled, batches, queue.size(), peakQueued);
    }
}
