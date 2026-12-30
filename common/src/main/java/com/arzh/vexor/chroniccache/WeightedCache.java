package com.arzh.vexor.chroniccache;
import java.util.Iterator;import java.util.LinkedHashMap;import java.util.Map;import java.util.Objects;
import java.util.function.BiConsumer;import java.util.function.Function;
/** Bounded weighted LRU cache. Budget is by weight (bytes by convention), not just entry count.
 * Optional per-entry TTL (0 = never expires). Eviction is least-recently-used first.
 * All methods synchronized: safe to share; hot single-thread callers may still prefer confinement.
 * Never cache mutable gameplay state as shared values. */
public final class WeightedCache<K,V> implements Trimable {
    private static final class Entry<V>{V value;long weight;long expiresAtNanos;
        Entry(V v,long w,long e){value=v;weight=w;expiresAtNanos=e;}}
    private final String name; private final long maxWeight; private final int maxEntries;
    private final long ttlNanos; private final Weigher<K,V> weigher;
    private final LinkedHashMap<K,Entry<V>> map=new LinkedHashMap<>(64,0.75f,true);
    private BiConsumer<K,V> evictionListener;
    private long weight,hits,misses,puts,evictions,expirations;
    public WeightedCache(String name,long maxWeight,int maxEntries,Weigher<K,V> weigher){this(name,maxWeight,maxEntries,0,weigher);}
    public WeightedCache(String name,long maxWeight,int maxEntries,long ttlMillis,Weigher<K,V> weigher){
        this.name=Objects.requireNonNull(name); if(maxWeight<1)throw new IllegalArgumentException("maxWeight");
        if(maxEntries<1)throw new IllegalArgumentException("maxEntries"); if(ttlMillis<0)throw new IllegalArgumentException("ttl");
        this.maxWeight=maxWeight;this.maxEntries=maxEntries;this.ttlNanos=ttlMillis*1_000_000L;
        this.weigher=Objects.requireNonNull(weigher);
    }
    public static <K,V> WeightedCache<K,V> entryCounted(String name,int maxEntries){
        return new WeightedCache<>(name,maxEntries,maxEntries,(k,v)->1L);
    }
    @Override public String name(){return name;}
    public synchronized void setEvictionListener(BiConsumer<K,V> l){evictionListener=l;}
    public synchronized V get(K key){
        Entry<V> e=map.get(key);
        if(e==null){misses++;return null;}
        if(expired(e)){removeEntry(key,e);expirations++;misses++;return null;}
        hits++;return e.value;
    }
    /** Compute outside the cache lock (a slow loader must not stall
     *  trims/gets, and a loader that touches this cache must not
     *  deadlock). Two racing misses may both compute; last put wins. */
    public V getOrCompute(K key,Function<K,V> loader){
        V v=get(key); if(v!=null)return v;
        v=Objects.requireNonNull(loader.apply(key),"loader returned null");
        put(key,v); return v;
    }
    /** @return false if the entry alone exceeds the whole budget (not stored). */
    public synchronized boolean put(K key,V value){
        Objects.requireNonNull(key);Objects.requireNonNull(value);
        long w=Math.max(1,weigher.weigh(key,value));
        if(w>maxWeight)return false;
        Entry<V> old=map.remove(key); if(old!=null)weight-=old.weight;
        map.put(key,new Entry<>(value,w,ttlNanos==0?0:System.nanoTime()+ttlNanos));
        weight+=w;puts++; evictOverflow(); return true;
    }
    public synchronized V remove(K key){Entry<V> e=map.remove(key);if(e==null)return null;weight-=e.weight;return e.value;}
    public synchronized boolean containsKey(K key){Entry<V> e=map.get(key);return e!=null&&!expired(e);}
    public synchronized int size(){return map.size();}
    public synchronized long currentWeight(){return weight;}
    public long maxWeight(){return maxWeight;}
    @Override public synchronized void trimToFraction(double fraction){
        double f=Math.max(0,Math.min(1,fraction)); long target=(long)(maxWeight*f);
        Iterator<Map.Entry<K,Entry<V>>> it=map.entrySet().iterator();
        while(weight>target&&it.hasNext()){Map.Entry<K,Entry<V>> e=it.next();it.remove();
            weight-=e.getValue().weight;evictions++;notifyEvict(e.getKey(),e.getValue().value);}
    }
    @Override public synchronized void clearSoftCaches(){
        if(evictionListener!=null)map.forEach((k,e)->notifyEvict(k,e.value));
        map.clear();weight=0;
    }
    /** Removes expired entries; returns how many. No-op without TTL. */
    public synchronized int purgeExpired(){
        if(ttlNanos==0)return 0; int n=0;
        Iterator<Map.Entry<K,Entry<V>>> it=map.entrySet().iterator();
        while(it.hasNext()){Map.Entry<K,Entry<V>> e=it.next();
            if(expired(e.getValue())){it.remove();weight-=e.getValue().weight;expirations++;n++;}}
        return n;
    }
    @Override public synchronized CacheMetrics metrics(){
        return new CacheMetrics(hits,misses,puts,evictions,expirations,weight,maxWeight,map.size(),maxEntries);
    }
    private boolean expired(Entry<V> e){return e.expiresAtNanos!=0&&System.nanoTime()>=e.expiresAtNanos;}
    private void removeEntry(K k,Entry<V> e){map.remove(k);weight-=e.weight;}
    private void evictOverflow(){
        Iterator<Map.Entry<K,Entry<V>>> it=map.entrySet().iterator();
        while((weight>maxWeight||map.size()>maxEntries)&&it.hasNext()){
            Map.Entry<K,Entry<V>> e=it.next();it.remove();
            weight-=e.getValue().weight;evictions++;notifyEvict(e.getKey(),e.getValue().value);}
    }
    private void notifyEvict(K k,V v){if(evictionListener!=null)evictionListener.accept(k,v);}
}
