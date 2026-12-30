package com.arzh.vexor.chroniccache;
import java.util.Objects;import java.util.function.Function;
/** Segmented LRU: new entries enter a small probationary segment; a hit there promotes
 * the entry to the protected segment, so one-hit wonders cannot flush proven-hot data.
 * Weight budget is split by {@code protectedFraction}. Synchronized via the segments. */
public final class SegmentedCache<K,V> implements Trimable {
    private final String name;
    private final WeightedCache<K,V> probation,protectedSeg;
    public SegmentedCache(String name,long maxWeight,int maxEntries,double protectedFraction,Weigher<K,V> weigher){
        this.name=Objects.requireNonNull(name);
        if(protectedFraction<=0||protectedFraction>=1)throw new IllegalArgumentException("protectedFraction");
        long protectedWeight=Math.max(1,(long)(maxWeight*protectedFraction));
        int protectedEntries=Math.max(1,(int)(maxEntries*protectedFraction));
        this.protectedSeg=new WeightedCache<>(name+":protected",protectedWeight,protectedEntries,weigher);
        this.probation=new WeightedCache<>(name+":probation",Math.max(1,maxWeight-protectedWeight),
                Math.max(1,maxEntries-protectedEntries),weigher);
    }
    @Override public String name(){return name;}
    public synchronized V get(K key){
        V v=protectedSeg.get(key); if(v!=null)return v;
        v=probation.get(key);
        if(v!=null){probation.remove(key);protectedSeg.put(key,v);} // promote on second touch
        return v;
    }
    public V getOrCompute(K key,Function<K,V> loader){ // compute outside lock, see WeightedCache
        V v=get(key); if(v!=null)return v;
        v=Objects.requireNonNull(loader.apply(key),"loader returned null"); put(key,v); return v;
    }
    public synchronized boolean put(K key,V value){
        if(protectedSeg.containsKey(key))return protectedSeg.put(key,value);
        return probation.put(key,value);
    }
    public synchronized V remove(K key){V v=protectedSeg.remove(key);return v!=null?v:probation.remove(key);}
    public synchronized int size(){return probation.size()+protectedSeg.size();}
    @Override public synchronized void trimToFraction(double fraction){
        double f=Math.max(0,Math.min(1,fraction));
        probation.trimToFraction(f); protectedSeg.trimToFraction(f);
    }
    @Override public synchronized void clearSoftCaches(){probation.clearSoftCaches();protectedSeg.clearSoftCaches();}
    @Override public synchronized CacheMetrics metrics(){
        CacheMetrics a=probation.metrics(),b=protectedSeg.metrics();
        return new CacheMetrics(a.hits()+b.hits(),a.misses()+b.misses(),a.puts()+b.puts(),
            a.evictions()+b.evictions(),a.expirations()+b.expirations(),
            a.currentWeight()+b.currentWeight(),a.maxWeight()+b.maxWeight(),
            a.entries()+b.entries(),a.maxEntries()+b.maxEntries());
    }
}
