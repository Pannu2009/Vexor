package com.arzh.vexor.chroniccache;
import java.util.Objects;import java.util.concurrent.ConcurrentHashMap;
/** Hash-consing for immutable values: equal values collapse to one canonical instance,
 * so duplicates can be GC'd and identity comparison works. Bounded: once {@code maxEntries}
 * is reached, new values pass through uncanonicalised rather than growing without limit.
 * Only for immutable values; never canonicalise mutable gameplay state. */
public final class DedupCache<T> {
    private final ConcurrentHashMap<T,T> canonical=new ConcurrentHashMap<>();
    private final int maxEntries; private long deduped,passedThrough;
    public DedupCache(int maxEntries){if(maxEntries<1)throw new IllegalArgumentException("maxEntries");this.maxEntries=maxEntries;}
    public T intern(T value){
        Objects.requireNonNull(value);
        T existing=canonical.get(value);
        if(existing!=null){deduped++;return existing;}
        if(canonical.size()>=maxEntries){passedThrough++;return value;}
        T raced=canonical.putIfAbsent(value,value);
        if(raced!=null){deduped++;return raced;}
        return value;
    }
    public int size(){return canonical.size();}
    public long dedupedCount(){return deduped;}
    public long passedThroughCount(){return passedThrough;}
    /** Full clear for resource reload / world change. Previously returned instances stay valid. */
    public void clear(){canonical.clear();}
}
