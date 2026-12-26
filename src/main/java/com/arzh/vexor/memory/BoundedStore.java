package com.arzh.vexor.memory;
import java.util.*;
import java.util.function.ToLongFunction;
/**
 * Cache bounded by entry count AND caller-weighed bytes; eldest (least
 * recently accessed) evicted until within both bounds. An entry heavier
 * than the whole byte bound is not stored (fail-open: caller keeps its
 * reference). Defaults: 8192 entries / 64 MiB — 64 MiB is 1/32 of a
 * 2 GiB heap assumption, stated and tunable via constructor.
 */
public final class BoundedStore<K,V> {
    public static final int DEFAULT_MAX_ENTRIES=8192;
    public static final long DEFAULT_MAX_BYTES=64L*1024*1024;
    private final int maxEntries; private final long maxBytes;
    private final ToLongFunction<V> weigher;
    private final LinkedHashMap<K,V> map=new LinkedHashMap<>(16,0.75f,true);
    private final HeapAccountant accountant=new HeapAccountant();
    private final CacheCounters counters=new CacheCounters();
    private volatile boolean enabled=true;
    public BoundedStore(ToLongFunction<V> weigher){this(DEFAULT_MAX_ENTRIES,DEFAULT_MAX_BYTES,weigher);}
    public BoundedStore(int maxEntries,long maxBytes,ToLongFunction<V> weigher){
        if(maxEntries<1||maxBytes<1) throw new IllegalArgumentException("bounds must be positive");
        this.maxEntries=maxEntries; this.maxBytes=maxBytes;
        this.weigher=Objects.requireNonNull(weigher);
    }
    public void setEnabled(boolean e){enabled=e;}
    public CacheCounters counters(){return counters;}
    public HeapAccountant accountant(){return accountant;}
    public synchronized int size(){return map.size();}
    public synchronized V get(K key){
        V v=map.get(key);
        if(v!=null) counters.hit(); else counters.miss();
        return v;
    }
    /** Returns true if stored. */
    public synchronized boolean put(K key,V value){
        Objects.requireNonNull(key); Objects.requireNonNull(value);
        if(!enabled) return false;
        long weight=Math.max(0,weigher.applyAsLong(value));
        if(weight>maxBytes){ counters.oversizeRejected(); return false; }
        V old=map.remove(key);
        if(old!=null) accountant.removed(Math.max(0,weigher.applyAsLong(old)));
        map.put(key,value); accountant.added(weight);
        evictUntilWithinBounds();
        return map.containsKey(key);
    }
    private void evictUntilWithinBounds(){
        while(map.size()>maxEntries || accountant.snapshot().bytes()>maxBytes){
            Iterator<Map.Entry<K,V>> it=map.entrySet().iterator();
            if(!it.hasNext()) break;
            Map.Entry<K,V> eldest=it.next(); it.remove();
            accountant.removed(Math.max(0,weigher.applyAsLong(eldest.getValue())));
            counters.evicted();
        }
    }
    public synchronized void clear(){
        for(V v:map.values()) accountant.removed(Math.max(0,weigher.applyAsLong(v)));
        map.clear();
    }
}
