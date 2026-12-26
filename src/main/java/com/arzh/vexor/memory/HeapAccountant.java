package com.arzh.vexor.memory;
import java.util.concurrent.atomic.AtomicLong;
/** Exact accounting fed only by real store events; no estimates. */
public final class HeapAccountant {
    private final AtomicLong entries=new AtomicLong(), bytes=new AtomicLong();
    void added(long weight){entries.incrementAndGet(); bytes.addAndGet(weight);}
    void removed(long weight){entries.decrementAndGet(); bytes.addAndGet(-weight);}
    public Snapshot snapshot(){return new Snapshot(entries.get(),bytes.get());}
    public record Snapshot(long entries,long bytes){}
}
