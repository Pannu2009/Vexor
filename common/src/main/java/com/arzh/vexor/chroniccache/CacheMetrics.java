package com.arzh.vexor.chroniccache;
/** Immutable point-in-time cache counters. Weight is in caller-defined units (bytes by convention). */
public record CacheMetrics(long hits,long misses,long puts,long evictions,long expirations,
                           long currentWeight,long maxWeight,int entries,int maxEntries){
    public double hitRate(){long total=hits+misses;return total==0?0.0:(double)hits/total;}
    public double weightFraction(){return maxWeight<=0?0.0:(double)currentWeight/maxWeight;}
}
