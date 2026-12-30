package com.arzh.vexor.dynamicfix.dynamicresources;

import it.unimi.dsi.fastutil.Function;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceLinkedOpenHashMap;
import net.minecraft.client.resources.model.BakedModel;

import java.util.concurrent.locks.StampedLock;

/**
 * Small identity-keyed, recency-ordered cache of baked models. Reads run
 * under a shared stamp; only population and clearing take the write stamp.
 */
public class DynamicModelCache<K> {
    private static final int CAPACITY = 1000;

    private final Reference2ReferenceLinkedOpenHashMap<K, BakedModel> entries =
            new Reference2ReferenceLinkedOpenHashMap<>();
    private final StampedLock guard = new StampedLock();
    private final Function<K, BakedModel> loader;
    private final boolean cacheNullResults;

    public DynamicModelCache(Function<K, BakedModel> modelRetriever, boolean allowNulls) {
        this.loader = modelRetriever;
        this.cacheNullResults = allowNulls;
    }

    public void clear() {
        long stamp = this.guard.writeLock();
        try {
            this.entries.clear();
        } finally {
            this.guard.unlock(stamp);
        }
    }

    public BakedModel get(K key) {
        BakedModel cached = this.readEntry(key);
        if (cached != null || (this.cacheNullResults && this.hasEntry(key))) {
            return cached;
        }
        return this.populate(key);
    }

    private BakedModel readEntry(K key) {
        long stamp = this.guard.readLock();
        try {
            return this.entries.get(key);
        } finally {
            this.guard.unlock(stamp);
        }
    }

    private boolean hasEntry(K key) {
        long stamp = this.guard.readLock();
        try {
            return this.entries.containsKey(key);
        } finally {
            this.guard.unlock(stamp);
        }
    }

    private BakedModel populate(K key) {
        BakedModel model = this.loader.apply(key);
        long stamp = this.guard.writeLock();
        try {
            this.entries.putAndMoveToFirst(key, model);
            if (this.entries.size() >= CAPACITY) {
                this.entries.removeLast();
            }
        } finally {
            this.guard.unlock(stamp);
        }
        return model;
    }
}
