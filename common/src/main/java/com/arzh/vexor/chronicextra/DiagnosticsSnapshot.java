package com.arzh.vexor.chronicextra;

import com.arzh.vexor.chronicbrain.ChronicBrain;
import com.arzh.vexor.chroniccache.CacheMetrics;
import com.arzh.vexor.chroniccache.CacheRegistry;
import com.arzh.vexor.chroniccore.ChronicSuiteInit;
import com.arzh.vexor.chroniccore.MetricsSnapshot;
import com.arzh.vexor.chronicdisk.ChronicDisk;
import com.arzh.vexor.chronicload.BoundedLoadScheduler;
import com.arzh.vexor.chronicstore.ChronicStore;
import com.arzh.vexor.chronicstream.ChronicStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One read-only diagnostics sample for the ChronicExtra Diagnostics tab:
 * workers, queues, memory pressure and caches. {@link #collect} reads the
 * live suite through {@link ChronicSuiteInit} accessors and never throws —
 * a missing or failed piece reports as unknown (-1 / "off"), matching the
 * suite's fail-open rule. Pure formatting lives in {@link #lines(boolean)}
 * so it is unit-testable without Minecraft.
 */
public record DiagnosticsSnapshot(
        boolean safeMode,
        String chronicxModeConfigured,
        String chronicxModeEffective,
        int workersConfigured,
        int workersResolved,
        String brainState,
        int brainScore,
        boolean brainObserveOnly,
        boolean brainDisabled,
        long heapUsedBytes,
        long heapMaxBytes,
        int meshingQueueDepth,
        int loadQueued,
        int loadPeakQueued,
        int streamQueued,
        long streamResidentBytes,
        long cacheWeightBytes,
        long cacheMaxWeightBytes,
        Map<String, CacheMetrics> caches,
        int storeLiveBlobs,
        long storeLiveBytes,
        int diskEntries,
        long diskBytes,
        long diskMaxBytes) {

    /** Unknown-count sentinel, same convention as MetricsSnapshot. */
    public static final int UNKNOWN = -1;

    public static DiagnosticsSnapshot collect(ChronicExtraOptions opt) {
        ChronicBrain brain = quiet(ChronicSuiteInit::brain);
        MetricsSnapshot metrics = brain == null ? null
                : brain.lastSnapshot().orElse(null);
        CacheRegistry registry = quiet(ChronicSuiteInit::caches);
        BoundedLoadScheduler loader = quiet(ChronicSuiteInit::loader);
        ChronicStream<String, Object> stream = quiet(ChronicSuiteInit::stream);
        ChronicStore store = quiet(ChronicSuiteInit::store);
        ChronicDisk disk = quiet(ChronicSuiteInit::disk);

        long heapUsed = metrics != null ? metrics.heapUsedBytes()
                : Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long heapMax = metrics != null && metrics.heapMaxBytes() > 0
                ? metrics.heapMaxBytes() : Runtime.getRuntime().maxMemory();
        Map<String, CacheMetrics> caches = registry == null ? Map.of()
                : quiet(registry::snapshot, Map.of());
        ChronicStore.Snapshot storeSnap = store == null ? null : quiet(store::snapshot);
        ChronicDisk.DiskStats diskStats = disk == null ? null : quiet(disk::stats);
        BoundedLoadScheduler.Stats loadStats = loader == null ? null : quiet(loader::stats);
        ChronicStream.Stats streamStats = stream == null ? null : quiet(stream::stats);

        return new DiagnosticsSnapshot(
                opt.safeMode(),
                opt.chronicx.mode,
                opt.effectiveChronicXMode(),
                opt.chronicx.workerThreads,
                resolveWorkers(opt.effectiveWorkerThreads(),
                        Runtime.getRuntime().availableProcessors()),
                brain == null ? "not running" : String.valueOf(brain.state()),
                brain == null ? UNKNOWN : brain.lastScore(),
                opt.effectiveBrainObserveOnly(),
                brain != null && brain.isDisabled(),
                heapUsed, heapMax,
                metrics == null ? UNKNOWN : metrics.meshingQueueDepth(),
                loadStats == null ? UNKNOWN : loadStats.queued(),
                loadStats == null ? UNKNOWN : loadStats.peakQueued(),
                streamStats == null ? UNKNOWN : streamStats.queued(),
                streamStats == null ? UNKNOWN : streamStats.residentBytes(),
                registry == null ? UNKNOWN : registry.totalWeight(),
                registry == null ? UNKNOWN : registry.totalMaxWeight(),
                caches,
                storeSnap == null ? UNKNOWN : storeSnap.liveBlobs(),
                storeSnap == null ? UNKNOWN : storeSnap.liveBytes(),
                diskStats == null ? UNKNOWN : diskStats.entryCount(),
                diskStats == null ? UNKNOWN : diskStats.currentBytes(),
                diskStats == null ? UNKNOWN : diskStats.maxBytes());
    }

    /**
     * Worker count actually used. Mirrors HostConfig.resolvedWorkerThreads
     * (auto = processors-1, capped at 4, at least 1); keep the two in sync.
     */
    static int resolveWorkers(int configured, int availableProcessors) {
        if (configured > 0) return configured;
        return Math.max(1, Math.min(4, Math.max(1, availableProcessors - 1)));
    }

    /** Human lines for the Diagnostics tab. Verbose adds one line per cache. */
    public List<String> lines(boolean verbose) {
        List<String> out = new ArrayList<>();
        out.add("Safe mode: " + (safeMode ? "ON (vanilla terrain, 1 worker, brain observe-only)" : "OFF"));
        out.add("ChronicX: configured=" + chronicxModeConfigured
                + " effective=" + chronicxModeEffective
                + " workers=" + workersResolved
                + (workersConfigured == 0 ? " (auto)" : ""));
        out.add("Brain: " + brainState
                + (brainScore >= 0 ? " score=" + brainScore : "")
                + (brainObserveOnly ? " observe-only" : " actions on")
                + (brainDisabled ? " DISABLED (fault, fail-open)" : ""));
        out.add("Heap: " + mb(heapUsedBytes) + " / " + mb(heapMaxBytes) + " MB");
        out.add("Queues: meshing=" + num(meshingQueueDepth)
                + " load=" + num(loadQueued) + " (peak " + num(loadPeakQueued) + ")"
                + " stream=" + num(streamQueued));
        out.add("Cache: " + mb(cacheWeightBytes) + " / " + mb(cacheMaxWeightBytes) + " MB"
                + "  store=" + num(storeLiveBlobs) + " blobs (" + mb(storeLiveBytes) + " MB)"
                + "  stream resident=" + mb(streamResidentBytes) + " MB");
        out.add(diskEntries < 0 ? "Disk cache: off / unavailable"
                : "Disk cache: " + diskEntries + " entries, "
                        + mb(diskBytes) + " / " + mb(diskMaxBytes) + " MB");
        if (verbose) {
            caches.forEach((name, m) -> out.add("  " + name + ": " + m.entries()
                    + " entries, " + mb(m.currentWeight()) + "/" + mb(m.maxWeight())
                    + " MB, hit " + Math.round(m.hitRate() * 100) + "%, evict "
                    + m.evictions()));
        }
        return out;
    }

    private static String num(long v) { return v < 0 ? "?" : Long.toString(v); }
    private static String mb(long bytes) {
        return bytes < 0 ? "?" : Long.toString(bytes / (1024L * 1024L));
    }

    private interface Supplier<T> { T get() throws Exception; }

    private static <T> T quiet(Supplier<T> s) { return quiet(s, null); }

    private static <T> T quiet(Supplier<T> s, T fallback) {
        try { T v = s.get(); return v == null ? fallback : v; }
        catch (Throwable t) { return fallback; }
    }
}
