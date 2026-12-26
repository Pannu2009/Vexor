package com.arzh.vexor.memory;
import java.util.concurrent.atomic.AtomicLong;
/** Diagnostics counters shared by memory behaviours. */
public final class CacheCounters {
    private final AtomicLong hits=new AtomicLong(), misses=new AtomicLong(),
        evictions=new AtomicLong(), failures=new AtomicLong(), oversize=new AtomicLong();
    public void hit(){hits.incrementAndGet();}
    public void miss(){misses.incrementAndGet();}
    public void evicted(){evictions.incrementAndGet();}
    public void failed(){failures.incrementAndGet();}
    public void oversizeRejected(){oversize.incrementAndGet();}
    public Snapshot snapshot(){return new Snapshot(hits.get(),misses.get(),evictions.get(),failures.get(),oversize.get());}
    public record Snapshot(long hits,long misses,long evictions,long failures,long oversizeRejections){}
}
