package com.arzh.vexor.chroniccore;
import com.arzh.vexor.chronicbrain.*;
import com.arzh.vexor.chroniccache.CacheRegistry;
import com.arzh.vexor.chronicload.BoundedLoadScheduler;
import com.arzh.vexor.chronicstore.ChronicStore;
import com.arzh.vexor.chronicstream.ChronicStream;
import com.arzh.vexor.debugmodule.DebugModule;
import java.util.concurrent.*;
/** Chronic suite lifecycle: observe-only brain sampled on a daemon
 *  fixed-delay executor, fail-open init, explicit shutdown. */
public final class ChronicSuiteInit {
    private static volatile ChronicBrain brain; private static volatile CacheRegistry caches;
    private static volatile ChronicStore store; private static volatile BoundedLoadScheduler loader;
    private static volatile ChronicStream<String,Object> stream;
    private static ScheduledExecutorService executor;
    private static ScheduledFuture<?> future;
    private static Thread hook;
    private ChronicSuiteInit() {}
    public static synchronized void init() {
        if (brain != null) return;
        try {
            CacheRegistry c = new CacheRegistry(); ChronicStore s = new ChronicStore();
            BoundedLoadScheduler l = new BoundedLoadScheduler(256, 32);
            ChronicStream<String,Object> st = new ChronicStream<>(256);
            ChronicLog log = new ChronicLog() {
                public void info(String m,String x){DebugModule.info(m,x);}
                public void warn(String m,String x){DebugModule.warn(m,x);}
                public void error(String m,String x){DebugModule.error(m,x);}
                public void recordThrowable(String x,Throwable t){DebugModule.recordThrowable(x,t);}
            };
            BrainConfig cfg = BrainConfig.defaults();
            ChronicBrain b = ChronicBrain.builder(cfg, new PressureSampler(null, cfg.heapBudgetMb()))
                .log(log).trimmer(new MemoryTrimmer(){
                    public void trimToFraction(double f){c.trimAllToFraction(f);}
                    public void clearSoftCaches(){c.clearSoftCaches();}
                    public String name(){return "ChronicCache";}}).build();
            caches=c; store=s; loader=l; stream=st; brain=b;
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
            try { DebugModule.recordThrowable("ChronicBrain:init", t); } catch (Throwable ignored) {}
        }
    }
    public static synchronized void shutdown() {
        if (future != null) { future.cancel(false); future=null; }
        if (executor != null) { executor.shutdownNow(); executor=null; }
        if (hook != null) {
            try { Runtime.getRuntime().removeShutdownHook(hook); } catch (Throwable ignored) {}
            hook=null;
        }
        if (brain != null) brain.stop();
        brain=null; caches=null; store=null; loader=null; stream=null;
    }
    public static void onLevelUnload() {
        ChronicBrain b = brain; if (b != null) b.onLevelUnload();
    }
    public static ChronicBrain brain(){return brain;}
    public static CacheRegistry caches(){return caches;}
    public static ChronicStore store(){return store;}
    public static BoundedLoadScheduler loader(){return loader;}
    public static ChronicStream<String,Object> stream(){return stream;}
}
