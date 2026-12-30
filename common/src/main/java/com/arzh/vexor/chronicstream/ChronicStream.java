package com.arzh.vexor.chronicstream;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * On-demand resource streaming core (ChronicStream).
 *
 * <p>Own-code, pure Java, no Minecraft/host dependencies. Resources are
 * demanded through lazy {@link StreamHandle}s, loaded by {@link #pump(int)}
 * on the caller's thread in priority order, and their buffers are released
 * explicitly under a byte budget. A host supplies the loader, a byte sizer
 * and a buffer releaser (e.g. close a native texture/sound buffer).
 *
 * <ul>
 *   <li><b>Priority demand queue:</b> CRITICAL &gt; HIGH &gt; NORMAL &gt;
 *       LOW &gt; PREFETCH, FIFO inside one priority. Re-demanding a queued
 *       key upgrades its priority instead of duplicating work.</li>
 *   <li><b>Backpressure:</b> the queue is bounded. When full, a higher
 *       priority demand displaces (cancels) the lowest-priority queued
 *       request; otherwise the demand is rejected with
 *       {@link BackpressureException} rather than queueing without limit.</li>
 *   <li><b>Cancel obsolete:</b> each demand carries a generation (e.g.
 *       chunk/area epoch); {@link #cancelObsolete(long)} drops queued work
 *       from older generations. Ready/in-use resources are never cancelled.</li>
 *   <li><b>Buffer release:</b> reference-counted handles; {@link #evict}
 *       and {@link #evictToBudget(long)} release buffers of unreferenced
 *       READY resources (least-recently-used first), accounting bytes.</li>
 * </ul>
 * Not thread-safe by design: confine to one owner thread (or synchronise
 * externally). Loader failures land on the handle as FAILED with the error
 * kept; a later demand retries.
 */
public final class ChronicStream<K, V> {

    public record Stats(long demanded, long deduplicated, long rejected,
                        long displaced, long loaded, long failed,
                        long cancelled, long evicted, long bytesReleased,
                        int queued, long residentBytes, int peakQueued) {}

    private record Task<K, V>(StreamHandle<K, V> handle, Callable<V> loader) {}

    private final int queueCapacity;
    private final ToLongFunction<V> sizer;
    private final Consumer<V> releaser;
    private final Map<K, StreamHandle<K, V>> byKey = new LinkedHashMap<>();
    private final Map<K, Task<K, V>> queuedTasks = new LinkedHashMap<>();

    private long sequenceCounter;
    private long accessCounter;
    private volatile long residentBytes;

    /**
     * Background budget fraction set by ChronicBrain (CPU defer).
     * Volatile hand-off read by the owner thread in {@link #pump}.
     * 0 defers everything except CRITICAL demand, which is visible
     * work, not background.
     */
    private volatile double pumpBudgetFraction = 1.0;

    // RAM trim request hand-off: the brain's sampler thread records
    // the request, the owner thread applies it in pump/demand.
    // Evicting directly from the sampler thread would mutate this
    // not-thread-safe class off its owner thread.
    private volatile long trimRequestSeq;
    private volatile double trimRequestFraction = 1.0;
    private long appliedTrimSeq;
    private long demanded, deduplicated, rejected, displaced, loaded, failed;
    private long cancelled, evicted, bytesReleased;
    private int peakQueued;

    public ChronicStream(int queueCapacity, ToLongFunction<V> sizer, Consumer<V> releaser) {
        if (queueCapacity <= 0) throw new IllegalArgumentException("queueCapacity must be > 0");
        this.queueCapacity = queueCapacity;
        this.sizer = Objects.requireNonNull(sizer, "sizer");
        this.releaser = Objects.requireNonNull(releaser, "releaser");
    }

    /** Convenience: no native buffer to release, size unknown (0 bytes). */
    public ChronicStream(int queueCapacity) {
        this(queueCapacity, v -> 0L, v -> { });
    }

    public int queued() { return queuedTasks.size(); }
    public long residentBytes() { return residentBytes; }

    /** ChronicBrain CPU-defer hand-off; safe from any thread. */
    public void setPumpBudgetFraction(double fraction) {
        pumpBudgetFraction = Double.isNaN(fraction)
                ? 1.0 : Math.max(0.0, Math.min(1.0, fraction));
    }

    public double pumpBudgetFraction() { return pumpBudgetFraction; }

    /**
     * Request a RAM trim to {@code fraction} of currently resident
     * bytes (0 = clear soft). Safe from any thread; applied by the
     * owner thread on the next pump/demand, evicting unreferenced
     * LRU buffers only. In-use data is never freed.
     */
    public void requestTrim(double fraction) {
        trimRequestFraction = Double.isNaN(fraction)
                ? 1.0 : Math.max(0.0, Math.min(1.0, fraction));
        trimRequestSeq++;
    }

    /** Owner-thread: apply a pending trim request, if any. */
    public boolean applyPendingTrim() {
        long seq = trimRequestSeq;
        if (seq == appliedTrimSeq) return false;
        appliedTrimSeq = seq;
        evictToBudget((long) (residentBytes * trimRequestFraction));
        return true;
    }

    public StreamHandle<K, V> demand(K key, DemandPriority priority, Callable<V> loader) {
        return demand(key, priority, 0L, loader);
    }

    /**
     * Demand {@code key}. Ready/queued keys return the existing handle
     * (queued priority/generation upgraded); evicted/failed/cancelled keys
     * are re-queued.
     *
     * @throws BackpressureException if the queue is full and this demand
     *         cannot displace lower-priority queued work
     */
    public StreamHandle<K, V> demand(K key, DemandPriority priority, long generation,
                                     Callable<V> loader) {
        applyPendingTrim();
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(loader, "loader");
        demanded++;
        StreamHandle<K, V> handle = byKey.computeIfAbsent(key, StreamHandle::new);
        switch (handle.state()) {
            case READY -> {
                handle.touch(++accessCounter);
                deduplicated++;
                return handle;
            }
            case QUEUED, LOADING -> {
                handle.upgrade(priority, generation);
                deduplicated++;
                return handle;
            }
            default -> { /* UNLOADED/EVICTED/FAILED/CANCELLED: (re)queue below */ }
        }
        if (queuedTasks.size() >= queueCapacity) {
            StreamHandle<K, V> victim = lowestPriorityQueued();
            if (victim != null && priority.rank() > victim.priority().rank()) {
                cancelQueued(victim);
                displaced++;
            } else {
                rejected++;
                throw new BackpressureException(
                        "ChronicStream queue full (" + queueCapacity + "), retry later: " + key);
            }
        }
        handle.queue(priority, generation, ++sequenceCounter);
        queuedTasks.put(key, new Task<>(handle, loader));
        peakQueued = Math.max(peakQueued, queuedTasks.size());
        return handle;
    }

    private StreamHandle<K, V> lowestPriorityQueued() {
        StreamHandle<K, V> worst = null;
        for (Task<K, V> t : queuedTasks.values()) {
            StreamHandle<K, V> h = t.handle();
            if (worst == null
                    || h.priority().rank() < worst.priority().rank()
                    || (h.priority() == worst.priority() && h.sequence() > worst.sequence())) {
                worst = h;
            }
        }
        return worst;
    }

    private void cancelQueued(StreamHandle<K, V> handle) {
        queuedTasks.remove(handle.key());
        handle.markCancelled();
        cancelled++;
    }

    /** Cancel one queued demand; ready/in-use work is never cancelled. */
    public boolean cancel(K key) {
        StreamHandle<K, V> h = byKey.get(key);
        if (h == null || h.state() != StreamState.QUEUED) return false;
        cancelQueued(h);
        return true;
    }

    /** Cancel queued demands from generations older than {@code current}. */
    public int cancelObsolete(long currentGeneration) {
        return cancelQueuedIf(h -> h.generation() < currentGeneration);
    }

    /** Cancel queued demands matching a host rule (e.g. left the area). */
    public int cancelQueuedIf(Predicate<StreamHandle<K, V>> obsolete) {
        Objects.requireNonNull(obsolete, "obsolete");
        List<StreamHandle<K, V>> victims = new ArrayList<>();
        for (Task<K, V> t : queuedTasks.values()) {
            if (obsolete.test(t.handle())) victims.add(t.handle());
        }
        victims.forEach(this::cancelQueued);
        return victims.size();
    }

    /**
     * Load at most {@code maxTasks} demands, highest priority first (FIFO
     * within a priority). Failures are captured per handle, never abort
     * the pump. Returns tasks executed.
     */
    public int pump(int maxTasks) {
        if (maxTasks <= 0) throw new IllegalArgumentException("maxTasks must be > 0");
        applyPendingTrim();
        int allowed = pumpBudgetFraction == 0.0 ? 0
                : Math.max(1, (int) Math.floor(maxTasks * pumpBudgetFraction));
        boolean criticalOnly = allowed == 0 && pumpBudgetFraction == 0.0;
        if (criticalOnly) {
            allowed = maxTasks; // CRITICAL demand still served below
        }
        PriorityQueue<Task<K, V>> ordered = new PriorityQueue<>(
                Comparator.<Task<K, V>>comparingInt(t -> -t.handle().priority().rank())
                        .thenComparingLong(t -> t.handle().sequence()));
        ordered.addAll(queuedTasks.values());
        int ran = 0;
        while (ran < allowed && !ordered.isEmpty()) {
            Task<K, V> task = ordered.poll();
            StreamHandle<K, V> h = task.handle();
            if (h.state() != StreamState.QUEUED) continue;
            if (criticalOnly && h.priority() != DemandPriority.CRITICAL) {
                break; // queue is priority-ordered; rest is background
            }
            queuedTasks.remove(h.key());
            h.markLoading();
            try {
                V value = task.loader().call();
                long bytes = value == null ? 0L : Math.max(0L, sizer.applyAsLong(value));
                h.markReady(value, bytes, ++accessCounter);
                residentBytes += bytes;
                loaded++;
            } catch (Throwable t) {
                h.markFailed(t);
                failed++;
            }
            ran++;
        }
        return ran;
    }

    /** Pin a ready resource so eviction skips it. Returns false if not ready. */
    public boolean acquire(K key) {
        StreamHandle<K, V> h = byKey.get(key);
        if (h == null || h.state() != StreamState.READY) return false;
        h.incRef();
        h.touch(++accessCounter);
        return true;
    }

    /** Unpin; returns remaining ref count, or -1 if unknown. */
    public int release(K key) {
        StreamHandle<K, V> h = byKey.get(key);
        if (h == null) return -1;
        h.decRef();
        return h.refCount();
    }

    /**
     * Release one resource's buffer now. Refused while referenced — data in
     * use is never freed under its user. Handle becomes EVICTED and can be
     * re-demanded (reload from source).
     */
    public boolean evict(K key) {
        StreamHandle<K, V> h = byKey.get(key);
        if (h == null || h.state() != StreamState.READY || h.refCount() > 0) return false;
        long bytes = h.rawBytes();
        V buffer = h.detachBuffer();
        residentBytes -= bytes;
        bytesReleased += bytes;
        evicted++;
        if (buffer != null) releaser.accept(buffer);
        return true;
    }

    /**
     * Evict least-recently-used unreferenced buffers until resident bytes
     * fit {@code budgetBytes} (or only referenced buffers remain).
     * Returns bytes released by this call.
     */
    public long evictToBudget(long budgetBytes) {
        if (budgetBytes < 0) throw new IllegalArgumentException("budgetBytes must be >= 0");
        long freed = 0;
        while (residentBytes > budgetBytes) {
            StreamHandle<K, V> lru = null;
            for (StreamHandle<K, V> h : byKey.values()) {
                if (h.state() == StreamState.READY && h.refCount() == 0
                        && (lru == null || h.lastAccess() < lru.lastAccess())) {
                    lru = h;
                }
            }
            if (lru == null) break; // everything left is in use
            freed += lru.rawBytes();
            evict(lru.key());
        }
        return freed;
    }

    public Stats stats() {
        return new Stats(demanded, deduplicated, rejected, displaced, loaded,
                failed, cancelled, evicted, bytesReleased, queuedTasks.size(),
                residentBytes, peakQueued);
    }
}
