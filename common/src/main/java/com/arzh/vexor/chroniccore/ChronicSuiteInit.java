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
        init(diskRoot, BrainConfig.defaults(), 32, true);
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
