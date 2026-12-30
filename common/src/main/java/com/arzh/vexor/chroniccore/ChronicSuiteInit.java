package com.arzh.vexor.chroniccore;
import com.arzh.vexor.chronicbrain.*;
import com.arzh.vexor.chroniccore.BackgroundGate;
import com.arzh.vexor.chroniccore.MaintenanceTask;
import com.arzh.vexor.chroniccache.CacheMetrics;
import com.arzh.vexor.chroniccache.CacheRegistry;
import com.arzh.vexor.chroniccache.Trimable;
import com.arzh.vexor.chroniccache.WeightedCache;
import com.arzh.vexor.chroniccompact.IdInterner;
import com.arzh.vexor.chroniccompact.ScratchBuffers;
import com.arzh.vexor.chroniccompact.SectionStore;
import com.arzh.vexor.chronicdisk.ChronicDisk;
import com.arzh.vexor.chronicdisk.ChronicDiskConfig;
import com.arzh.vexor.chronicload.BoundedLoadScheduler;
import com.arzh.vexor.chronicstore.ChronicStore;
import com.arzh.vexor.chronicstore.ChronicStoreDiskBridge;
import com.arzh.vexor.chronicstream.ChronicStream;
import com.arzh.vexor.debugmodule.DebugModule;
import java.nio.file.Path;
import java.util.concurrent.*;
/** Chronic suite lifecycle: observe-only brain sampled on a daemon
 *  fixed-delay executor, fail-open init, explicit shutdown.
 *  Phase 2 wiring: ChronicDisk + ChronicStoreDiskBridge (derived-data
 *  SSD cache; its failure never takes the suite down), compact stores,
 *  and store/stream/derived-cache registered in the CacheRegistry so
 *  ChronicBrain pressure trims reach them. The disk cache is NOT
 *  registered: registry weight is RAM, disk bytes are not.
 *  Live actions: the brain runs ACTIVE here (BrainConfig.defaults
 *  stays observe-only as a library default; the suite opts in).
 *  BehaviorPolicy decisions dispatch to RAM trims (registry),
 *  CPU background defer (loader/stream pump budgets), chunk-queue
 *  order + extra-render budget (host gates registered later),
 *  idle maintenance (expired purge, disk limit, deletion-drain
 *  request) and stepwise RECOVERY restore. No System.gc, no chunk
 *  unload, no Minecraft state touched off its owning thread:
 *  cross-thread lanes are volatile hand-offs the owner applies. */
public final class ChronicSuiteInit {
    private static volatile ChronicBrain brain; private static volatile CacheRegistry caches;
    private static volatile ChronicStore store; private static volatile BoundedLoadScheduler loader;
    private static volatile ChronicStream<String,Object> stream;
    private static volatile ChronicDisk disk; private static volatile ChronicStoreDiskBridge bridge;
    private static volatile SectionStore sections; private static volatile IdInterner<String> interner;
    private static volatile WeightedCache<String,byte[]> derivedCache;
    private static ScheduledExecutorService executor;
    private static ScheduledFuture<?> future;
    private static ExecutorService maintenanceExecutor;
    private static volatile PressureSampler sampler;
    private static Thread hook;
    private ChronicSuiteInit() {}
    /** Default disk root: {@code vexor-cache/chronicdisk} under the game
     *  dir (the process working directory), overridable with the
     *  {@code vexor.chronicdisk.root} system property. */
    public static Path defaultDiskRoot() {
        String prop = System.getProperty("vexor.chronicdisk.root");
        return (prop != null && !prop.isBlank())
            ? Path.of(prop) : Path.of("vexor-cache", "chronicdisk");
    }
    public static synchronized void init() { init(defaultDiskRoot()); }
    public static synchronized void init(Path diskRoot) {
        init(diskRoot, null, 32, true); // null = live-action defaults
    }
    /** Settings-driven init (ChronicExtra Memory section). Null config =
     *  defaults; derived cache clamped 4..256 MiB; disk cache optional.
     *  Fail-open exactly like {@link #init(Path)}. */
    public static synchronized void init(Path diskRoot, BrainConfig brainConfig,
            int derivedCacheMb, boolean diskCacheEnabled) {
        if (brain != null) return;
        CacheRegistry c = null; ChronicStore s = null; BoundedLoadScheduler l = null;
        ChronicStream<String,Object> st = null; ChronicDisk d = null;
        ChronicStoreDiskBridge br = null; SectionStore sec = null;
        IdInterner<String> intern = null; WeightedCache<String,byte[]> derived = null;
        ChronicBrain b = null;
        try {
            c = new CacheRegistry(); s = new ChronicStore();
            l = new BoundedLoadScheduler(256, 32);
            st = new ChronicStream<>(256);
            sec = new SectionStore(); intern = new IdInterner<>();
            long derivedBytes = Math.max(4, Math.min(256, derivedCacheMb))
                * 1024L * 1024L;
            derived = new WeightedCache<>("ChronicDerived",
                derivedBytes, 4096, (k, v) -> v.length);
            c.register(derived);
            c.register(storeTrimable(s));
            c.register(streamTrimable(st));
            // Disk is fail-open on its own: a refused/unwritable cache
            // root leaves disk()/diskBridge() null, suite still runs.
            try {
                if (!diskCacheEnabled) throw new IllegalStateException("disk cache off");
                d = new ChronicDisk(ChronicDiskConfig.defaults(diskRoot));
                br = new ChronicStoreDiskBridge(s, d);
            } catch (Throwable t) {
                d = null; br = null;
                if (diskCacheEnabled) {
                    try { DebugModule.recordThrowable("ChronicDisk:init", t); }
                    catch (Throwable ignored) {}
                }
            }
            ChronicLog log = new ChronicLog() {
                public void info(String m,String x){DebugModule.info(m,x);}
                public void warn(String m,String x){DebugModule.warn(m,x);}
                public void error(String m,String x){DebugModule.error(m,x);}
                public void recordThrowable(String x,Throwable t){DebugModule.recordThrowable(x,t);}
            };
            // Live actions on unless caller config says observe (safe mode);
            BrainConfig cfg = brainConfig == null ? BrainConfig.defaults().withObserveOnly(false) : brainConfig;
            CacheRegistry registry = c;
            BoundedLoadScheduler loadLane = l;
            ChronicStream<String,Object> streamLane = st;
            ChronicStore storeLane = s;
            ChronicDisk diskLane = d;
            PressureSampler ps = new PressureSampler(null, cfg.heapBudgetMb());
            b = ChronicBrain.builder(cfg, ps)
                .log(log)
                .trimmer(new MemoryTrimmer(){
                    public void trimToFraction(double f){registry.trimAllToFraction(f);}
                    public void clearSoftCaches(){registry.clearSoftCaches();}
                    public String name(){return "ChronicCache";}})
                .backgroundGate(fraction -> {
                    loadLane.setPumpBudgetFraction(fraction);
                    streamLane.setPumpBudgetFraction(fraction);
                })
                .maintenanceTask(new MaintenanceTask() {
                    public String name() { return "ChronicSuite"; }
                    public void runSlice(long budgetMs) {
                        ExecutorService exec = maintenanceExecutor;
                        if (exec == null || exec.isShutdown()) return;
                        exec.execute(() -> {
                            guard("ChronicStore:maintenance",
                                () -> storeLane.drainDeletions(4096));
                            if (diskLane != null) guard("ChronicDisk:maintenance",
                                diskLane::enforceLimit);
                        });
                    }
                })
                .build();
            caches=c; store=s; loader=l; stream=st; disk=d; bridge=br;
            sections=sec; interner=intern; derivedCache=derived; sampler=ps; brain=b;
            maintenanceExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread th = new Thread(r, "vexor-chronic-maintenance");
                th.setDaemon(true); th.setPriority(Math.max(Thread.MIN_PRIORITY, 3));
                return th;
            });
            b.start();
            if (cfg.enabled()) {
                executor = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread th = new Thread(r, "vexor-chronicbrain-sampler");
                    th.setDaemon(true); th.setPriority(Math.max(Thread.MIN_PRIORITY, 3));
                    return th;
                });
                long interval = cfg.sampleIntervalMs();
                future = executor.scheduleWithFixedDelay(() -> {
                    try {
                        ChronicBrain cur = brain;
                        if (cur == null || cur.isDisabled()) { shutdown(); return; }
                        cur.tick(System.currentTimeMillis());
                    } catch (Throwable ignored) {}
                }, interval, interval, TimeUnit.MILLISECONDS);
                hook = new Thread(ChronicSuiteInit::shutdown, "vexor-chronicbrain-shutdown");
                try { Runtime.getRuntime().addShutdownHook(hook); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            brain=null; caches=null; store=null; loader=null; stream=null;
            disk=null; bridge=null; sections=null; interner=null; derivedCache=null;
            sampler=null;
            if (maintenanceExecutor != null) {
                maintenanceExecutor.shutdownNow(); maintenanceExecutor=null;
            }
            if (b != null) { try { b.stop(); } catch (Throwable ignored) {} }
            closeAll(l, st, c, s, d, sec, intern);
            try { DebugModule.recordThrowable("ChronicBrain:init", t); } catch (Throwable ignored) {}
        }
    }
    public static synchronized void shutdown() {
        if (future != null) { future.cancel(false); future=null; }
        if (executor != null) { executor.shutdownNow(); executor=null; }
        if (maintenanceExecutor != null) {
            maintenanceExecutor.shutdownNow(); maintenanceExecutor=null;
        }
        if (hook != null) {
            try { Runtime.getRuntime().removeShutdownHook(hook); } catch (Throwable ignored) {}
            hook=null;
        }
        ChronicBrain b = brain; CacheRegistry c = caches; ChronicStore s = store;
        BoundedLoadScheduler l = loader; ChronicStream<String,Object> st = stream;
        ChronicDisk d = disk; SectionStore sec = sections; IdInterner<String> intern = interner;
        brain=null; caches=null; store=null; loader=null; stream=null;
        disk=null; bridge=null; sections=null; interner=null; derivedCache=null;
        sampler=null;
        if (b != null) { try { b.stop(); } catch (Throwable ignored) {} }
        closeAll(l, st, c, s, d, sec, intern);
    }
    private static void closeAll(BoundedLoadScheduler l, ChronicStream<String,Object> st,
            CacheRegistry c, ChronicStore s, ChronicDisk d,
            SectionStore sec, IdInterner<String> intern) {
        if (l != null) guard("ChronicLoad:shutdown", () -> l.cancelAllQueued());
        if (st != null) guard("ChronicStream:shutdown", () -> {
            st.cancelQueuedIf(h -> true); st.evictToBudget(0); });
        if (c != null) guard("ChronicCache:shutdown", c::clearSoftCaches);
        if (s != null) guard("ChronicStore:shutdown", () -> {
            ChronicStore.LeakReport leaks = s.close();
            s.drainDeletions(Integer.MAX_VALUE);
            if (!leaks.isClean()) DebugModule.warn("ChronicStore",
                "shutdown leaks: " + leaks.liveBlobs() + " blobs, "
                + leaks.liveBytes() + " bytes, " + leaks.namedStillHeld().size()
                + " named still held");
        });
        if (d != null) guard("ChronicDisk:shutdown", () -> d.enforceLimit());
        if (sec != null) guard("ChronicCompact:shutdown", sec::clear);
        if (intern != null) guard("ChronicCompact:shutdown", intern::clear);
    }
    private interface Guarded { void run() throws Exception; }
    private static void guard(String context, Guarded action) {
        try { action.run(); }
        catch (Throwable t) {
            try { DebugModule.recordThrowable(context, t); } catch (Throwable ignored) {}
        }
    }
    private static Trimable storeTrimable(ChronicStore s) {
        return new Trimable() {
            public String name() { return "ChronicStore"; }
            public void trimToFraction(double f) { s.drainDeletions(Integer.MAX_VALUE); }
            public void clearSoftCaches() { s.drainDeletions(Integer.MAX_VALUE); }
            public CacheMetrics metrics() {
                ChronicStore.Snapshot snap = s.snapshot();
                return new CacheMetrics(snap.dedupHits(), 0, 0, 0, 0,
                    snap.liveBytes(), 0, snap.liveBlobs(), 0);
            }
        };
    }
    private static Trimable streamTrimable(ChronicStream<String,Object> st) {
        return new Trimable() {
            public String name() { return "ChronicStream"; }
            public void trimToFraction(double f) {
                double keep = Math.max(0, Math.min(1, f));
                st.evictToBudget((long) (st.residentBytes() * keep));
            }
            public void clearSoftCaches() { st.evictToBudget(0); }
            public CacheMetrics metrics() {
                ChronicStream.Stats stats = st.stats();
                return new CacheMetrics(stats.loaded(), stats.failed(),
                    stats.demanded(), stats.evicted(), 0,
                    stats.residentBytes(), 0, stats.queued(), 0);
            }
        };
    }
    public static void onLevelUnload() {
        ChronicBrain b = brain; if (b != null) b.onLevelUnload();
        BoundedLoadScheduler l = loader; if (l != null) guard("ChronicLoad:levelUnload", l::onLoadComplete);
    }
    /** Current brain phase, null before init / after shutdown. */
    public static ChronicBrain.BrainPhase phase() {
        ChronicBrain b = brain; return b == null ? null : b.phase();
    }
    /** Host lanes may start after the suite; false when brain absent. */
    public static boolean registerMeshingGate(MeshingGate gate) {
        ChronicBrain b = brain; if (b == null || gate == null) return false;
        b.registerMeshingGate(gate); return true;
    }
    public static boolean registerDistanceCap(DistanceCap cap) {
        ChronicBrain b = brain; if (b == null || cap == null) return false;
        b.registerDistanceCap(cap); return true;
    }
    public static boolean registerBackgroundGate(BackgroundGate gate) {
        ChronicBrain b = brain; if (b == null || gate == null) return false;
        b.registerBackgroundGate(gate); return true;
    }
    public static boolean registerMaintenanceTask(MaintenanceTask task) {
        ChronicBrain b = brain; if (b == null || task == null) return false;
        b.registerMaintenanceTask(task); return true;
    }
    /** Attach CPU/GPU/idle host signals to brain and sampler. */
    public static boolean setHostSignals(HostSignals signals) {
        ChronicBrain b = brain; if (b == null) return false;
        b.setHostSignals(signals);
        PressureSampler ps = sampler; if (ps != null) ps.setHostSignals(signals);
        return true;
    }
    public static ChronicBrain brain(){return brain;}
    public static CacheRegistry caches(){return caches;}
    public static ChronicStore store(){return store;}
    public static BoundedLoadScheduler loader(){return loader;}
    public static ChronicStream<String,Object> stream(){return stream;}
    public static ChronicDisk disk(){return disk;}
    public static ChronicStoreDiskBridge diskBridge(){return bridge;}
    public static SectionStore sectionStore(){return sections;}
    public static IdInterner<String> idInterner(){return interner;}
    public static WeightedCache<String,byte[]> derivedCache(){return derivedCache;}
    public static ScratchBuffers scratch(){return ScratchBuffers.current();}
}
