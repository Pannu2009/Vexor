package com.arzh.vexor.chroniccache;
/** A cache ChronicBrain / the registry can shrink under memory pressure. */
public interface Trimable {
    String name();
    /** Evict least-valuable entries until weight <= fraction * maxWeight. Fraction is clamped to [0,1]. */
    void trimToFraction(double fraction);
    /** Drop everything droppable (soft data). Hard/canonical data may survive in implementations that say so. */
    void clearSoftCaches();
    CacheMetrics metrics();
}
