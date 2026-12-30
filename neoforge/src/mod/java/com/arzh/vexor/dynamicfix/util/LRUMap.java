package com.arzh.vexor.dynamicfix.util;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;

import java.util.Map;
import java.util.Set;

/**
 * Access-ordered map: reads and writes move an entry to the newest end, so
 * trimming from the front drops the least recently used entries first.
 * Entries marked permanent are never trimmed and do not count against the
 * size budget.
 */
public class LRUMap<K, V> extends Object2ObjectLinkedOpenHashMap<K, V> {

    private Set<K> permanentEntries = Set.of();

    public LRUMap(Map<K, V> map) {
        super(map);
    }

    @Override
    public V put(K key, V value) {
        return putAndMoveToLast(key, value);
    }

    @Override
    @SuppressWarnings("unchecked")
    public V get(Object key) {
        return getAndMoveToLast((K) key);
    }

    public void setPermanentEntries(Set<K> permanentEntries) {
        this.permanentEntries = permanentEntries;
    }

    public void dropEntriesToMeetSize(int size) {
        int budget = size + this.permanentEntries.size();
        if (size() <= budget) {
            return;
        }
        int sizeBefore = size();
        var iterator = entrySet().iterator();
        while (size() > budget && iterator.hasNext()) {
            K key = iterator.next().getKey();
            if (key != null && !this.permanentEntries.contains(key)) {
                iterator.remove();
            }
        }
        trim(size() + size);
        if (DynamicFixPlatformHooks.INSTANCE.isDevEnv()) {
            DynamicFix.LOGGER.warn("Trimmed map from {} to {} entries", sizeBefore, budget);
        }
    }
}
