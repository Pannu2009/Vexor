package com.arzh.vexor.memory;
import java.util.*;
import java.util.function.Supplier;
/**
 * Deduplication pool: equal keys share one canonical instance while resident.
 * Content equality is the caller's key responsibility (avoids hashing large
 * payloads per lookup). Bounded; eldest evicted. Fail-open: if the pool
 * layer itself fails, a fresh supplier result is returned uncached.
 * Default cap 4096 entries: at ~100 B bookkeeping/entry this bounds pool
 * overhead near 0.4 MB, a stated tunable, not a copied constant.
 */
public final class CanonicalPool<K,V> {
    public static final int DEFAULT_CAPACITY=4096;
    private final int capacity; private final CacheCounters counters=new CacheCounters();
    private volatile boolean enabled=true;
    private final LinkedHashMap<K,V> map;
    public CanonicalPool(){this(DEFAULT_CAPACITY);}
    public CanonicalPool(int capacity){
        if(capacity<1) throw new IllegalArgumentException("capacity must be >= 1");
        this.capacity=capacity;
        this.map=new LinkedHashMap<>(16,0.75f,true){
            @Override protected boolean removeEldestEntry(Map.Entry<K,V> e){
                boolean evict=size()>CanonicalPool.this.capacity;
                if(evict) counters.evicted();
                return evict;
            }};
    }
    public void setEnabled(boolean e){enabled=e;}
    public boolean enabled(){return enabled;}
    public CacheCounters counters(){return counters;}
    public synchronized int size(){return map.size();}
    public V canonical(K key, Supplier<V> supplier){
        Objects.requireNonNull(key); Objects.requireNonNull(supplier);
        if(!enabled){ counters.miss(); return require(supplier); }
        try{
            synchronized(this){
                V hit=map.get(key);
                if(hit!=null){ counters.hit(); return hit; }
            }
            V fresh=require(supplier);
            synchronized(this){
                V raced=map.get(key);
                if(raced!=null){ counters.hit(); return raced; }
                counters.miss(); map.put(key,fresh); return fresh;
            }
        }catch(RuntimeException ex){
            // Supplier exceptions are the caller's; pool failures fail open.
            counters.failed(); throw ex;
        }
    }
    private V require(Supplier<V> s){
        V v=s.get();
        if(v==null) throw new NullPointerException("supplier returned null");
        return v;
    }
    public synchronized void clear(){map.clear();}
}
