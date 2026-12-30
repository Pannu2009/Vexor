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
 * </ul>
 * Not thread-safe by design: confine to one owner thread (or synchronise
 * externally), matching a game main/loading thread.
 */
public final class BoundedLoadScheduler<K, V> {

    public record Stats(long submitted, long deduplicated, long rejected,
                        long completed, long failed, long cancelled,
                        long batches, int queued, int peakQueued) {}

    private record Task<K, V>(LoadHandle<K, V> handle, Callable<V> loader) {}

    private final int capacity;
    private final int batchSize;
    private final Deque<Task<K, V>> queue = new ArrayDeque<>();
    private final Map<K, LoadHandle<K, V>> byKey = new LinkedHashMap<>();

    private long submitted, deduplicated, rejected, completed, failed, cancelled, batches;
    private int peakQueued;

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
        return true;
    }

    /** Cancel every queued request (e.g. reload superseded). Returns count. */
    public int cancelAllQueued() {
        int n = 0;
        for (Task<K, V> t : queue) {
            t.handle().markCancelled();
            n++;
        }
        queue.clear();
        cancelled += n;
        return n;
    }

    /** Forget a terminal handle so the key can load fresh. Queued/running kept. */
    public boolean forget(K key) {
        LoadHandle<K, V> h = byKey.get(key);
        if (h == null || !h.state().isTerminal()) return false;
        byKey.remove(key);
        return true;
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
            }
            ran++;
        }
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
