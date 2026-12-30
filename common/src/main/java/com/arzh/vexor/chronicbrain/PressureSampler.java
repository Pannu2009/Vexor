package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.MetricsSnapshot;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.List;

/**
 * Observe-only sampler over JDK MXBeans plus host-fed signals.
 * Pure Java, no Minecraft/NeoForge types. Reads are cheap; the only
 * allocation is the snapshot record itself.
 *
 * <p>Old generation is found by pool name ("Old"/"Tenured") and read
 * through collection usage when available, which is the live set after
 * GC rather than young-gen churn. Allocation rate is a lower-bound
 * estimate from heap growth between samples (growth hidden by a GC
 * inside the interval is not counted), which is enough for an early
 * warning signal.
 */
public final class PressureSampler implements MetricsSource {

    private volatile HostSignals host;
    private final long heapBudgetBytes;
    private final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
    private final List<GarbageCollectorMXBean> collectors =
            ManagementFactory.getGarbageCollectorMXBeans();
    private final MemoryPoolMXBean oldGenPool = findOldGenPool();
    private final BufferPoolMXBean directPool = findDirectPool();

    private boolean primed;
    private long prevTimestampMs;
    private long prevHeapUsedBytes;
    private long prevGcTimeMs;
    private long prevGcCount;

    public PressureSampler(HostSignals host, int heapBudgetMb) {
        this.host = host == null ? HostSignals.NONE : host;
        this.heapBudgetBytes = heapBudgetMb > 0
                ? heapBudgetMb * 1_048_576L : 0L;
    }

    public PressureSampler(HostSignals host) {
        this(host, 0);
    }

    /** Attach/replace host signals after construction (host lanes may
     *  start after the suite). Null restores {@link HostSignals#NONE}. */
    public void setHostSignals(HostSignals host) {
        this.host = host == null ? HostSignals.NONE : host;
    }

    public HostSignals hostSignals() {
        return host;
    }

    @Override
    public MetricsSnapshot sample(long nowMs) {
        MemoryUsage heap = memory.getHeapMemoryUsage();
        long heapUsed = Math.max(0L, heap.getUsed());
        long heapMax = heap.getMax() > 0 ? heap.getMax() : heap.getCommitted();
        if (heapBudgetBytes > 0) {
            heapMax = Math.min(heapMax, heapBudgetBytes);
        }

        long oldUsed = MetricsSnapshot.UNKNOWN_LONG;
        long oldMax = MetricsSnapshot.UNKNOWN_LONG;
        if (oldGenPool != null) {
            MemoryUsage usage = oldGenPool.getCollectionUsage();
            if (usage == null) {
                usage = oldGenPool.getUsage();
            }
            if (usage != null && usage.getMax() > 0) {
                oldUsed = Math.max(0L, usage.getUsed());
                oldMax = usage.getMax();
            }
        }

        long gcTime = 0L;
        long gcCount = 0L;
        for (GarbageCollectorMXBean collector : collectors) {
            if (collector.getCollectionTime() > 0) {
                gcTime += collector.getCollectionTime();
            }
            if (collector.getCollectionCount() > 0) {
                gcCount += collector.getCollectionCount();
            }
        }

        long direct = MetricsSnapshot.UNKNOWN_LONG;
        if (directPool != null) {
            direct = Math.max(0L, directPool.getMemoryUsed());
        }

        long intervalMs = 0L;
        long gcTimeDelta = 0L;
        long gcCountDelta = 0L;
        double allocRate = MetricsSnapshot.UNKNOWN_DOUBLE;
        if (primed && nowMs > prevTimestampMs) {
            intervalMs = nowMs - prevTimestampMs;
            gcTimeDelta = Math.max(0L, gcTime - prevGcTimeMs);
            gcCountDelta = Math.max(0L, gcCount - prevGcCount);
            long growth = heapUsed - prevHeapUsedBytes;
            allocRate = Math.max(0L, growth) * 1000.0 / intervalMs;
        }
        primed = true;
        prevTimestampMs = nowMs;
        prevHeapUsedBytes = heapUsed;
        prevGcTimeMs = gcTime;
        prevGcCount = gcCount;

        return MetricsSnapshot.builder(nowMs)
                .heap(heapUsed, heapMax)
                .oldGen(oldUsed, oldMax)
                .gc(gcTimeDelta, gcCountDelta, intervalMs)
                .allocRateBytesPerSec(allocRate)
                .directBytes(direct)
                .frameP95Ms(safeFrameP95())
                .meshingQueueDepth(safeQueueDepth())
                .loadedChunks(safeLoadedChunks())
                .build();
    }

    // Host reads are isolated: a broken host signal reads as UNKNOWN,
    // it never takes the sampler (and the brain) down with it.
    private double safeFrameP95() {
        try {
            return host.frameP95Ms();
        } catch (RuntimeException e) {
            return MetricsSnapshot.UNKNOWN_DOUBLE;
        }
    }

    private int safeQueueDepth() {
        try {
            return host.meshingQueueDepth();
        } catch (RuntimeException e) {
            return MetricsSnapshot.UNKNOWN_INT;
        }
    }

    private int safeLoadedChunks() {
        try {
            return host.loadedChunks();
        } catch (RuntimeException e) {
            return MetricsSnapshot.UNKNOWN_INT;
        }
    }

    private static MemoryPoolMXBean findOldGenPool() {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() != MemoryType.HEAP) {
                continue;
            }
            String name = pool.getName();
            if (name.contains("Old") || name.contains("Tenured")) {
                return pool;
            }
        }
        return null;
    }

    private static BufferPoolMXBean findDirectPool() {
        for (BufferPoolMXBean pool
                : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            if ("direct".equals(pool.getName())) {
                return pool;
            }
        }
        return null;
    }
}
