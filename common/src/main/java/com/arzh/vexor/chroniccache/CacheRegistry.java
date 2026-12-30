package com.arzh.vexor.chroniccache;
import java.util.ArrayList;import java.util.LinkedHashMap;import java.util.List;import java.util.Map;import java.util.Objects;
/** Registry of named caches with byte budgets, so ChronicBrain can see total weight,
 * trim everything under pressure, and clear soft caches on reload/world change in one call.
 * One cache per name; re-registering a name replaces the old cache. */
public final class CacheRegistry {
    private final Map<String,Trimable> caches=new LinkedHashMap<>();
    public synchronized <T extends Trimable> T register(T cache){
        Objects.requireNonNull(cache); caches.put(cache.name(),cache); return cache;
    }
    public synchronized Trimable get(String name){return caches.get(name);}
    public synchronized boolean unregister(String name){return caches.remove(name)!=null;}
    public synchronized List<String> names(){return new ArrayList<>(caches.keySet());}
    public synchronized long totalWeight(){long t=0;for(Trimable c:caches.values())t+=c.metrics().currentWeight();return t;}
    public synchronized long totalMaxWeight(){long t=0;for(Trimable c:caches.values())t+=c.metrics().maxWeight();return t;}
    public synchronized Map<String,CacheMetrics> snapshot(){
        Map<String,CacheMetrics> out=new LinkedHashMap<>();
        caches.forEach((n,c)->out.put(n,c.metrics())); return out;
    }
    /** Trim every cache to the same fraction of its own budget (memory-pressure response). */
    public synchronized void trimAllToFraction(double fraction){for(Trimable c:caches.values())c.trimToFraction(fraction);}
    /** Trim proportionally only until total weight fits {@code totalBudget}; largest caches shrink most. */
    public synchronized void trimToTotalBudget(long totalBudget){
        long total=totalWeight(); if(total<=totalBudget||total==0)return;
        double keep=(double)totalBudget/total;
        for(Trimable c:caches.values()){
            CacheMetrics m=c.metrics();
            if(m.maxWeight()>0)c.trimToFraction(Math.min(1.0,(m.currentWeight()*keep)/m.maxWeight()));
        }
    }
    public synchronized void clearSoftCaches(){for(Trimable c:caches.values())c.clearSoftCaches();}
    /** One-line-per-cache summary for a debug screen. No per-access logging anywhere. */
    public synchronized String summary(){
        StringBuilder sb=new StringBuilder();
        caches.forEach((n,c)->{CacheMetrics m=c.metrics();
            sb.append(n).append(": ").append(m.entries()).append(" entries, ")
              .append(m.currentWeight()).append('/').append(m.maxWeight()).append(" weight, hit ")
              .append(String.format("%.1f%%",m.hitRate()*100)).append(", evict ").append(m.evictions()).append('\n');});
        return sb.toString();
    }
}
