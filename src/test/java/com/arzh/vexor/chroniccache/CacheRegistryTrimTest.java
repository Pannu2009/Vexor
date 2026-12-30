package com.arzh.vexor.chroniccache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Registry-wide trim regression tests: the memory-pressure path ChronicBrain
 * drives through CacheRegistry. (Single-cache LRU/TTL behaviour and basic
 * register/unregister are covered by SchedulerCacheRegressionTest.)
 * Entry-counted caches weigh 1 per entry, so weight == entry count here.
 */
@Timeout(30)
class CacheRegistryTrimTest {

    private static WeightedCache<String, String> filled(
            CacheRegistry reg, String name, int maxEntries, int entries) {
        var cache = reg.register(WeightedCache.<String, String>entryCounted(name, maxEntries));
        for (int i = 0; i < entries; i++) cache.put(name + i, "v" + i);
        return cache;
    }

    @Test
    void trimAllToFractionTrimsEachCacheToFractionOfOwnBudgetKeepingNewest() {
        var reg = new CacheRegistry();
        var a = filled(reg, "a", 10, 10);
        var b = filled(reg, "b", 4, 4);
        assertEquals(14, reg.totalWeight());
        assertEquals(14, reg.totalMaxWeight());

        reg.trimAllToFraction(0.5);

        // Each cache keeps half of its own budget, LRU (oldest) evicted first.
        assertEquals(5, a.size());
        assertEquals(2, b.size());
        assertEquals(7, reg.totalWeight());
        assertFalse(a.containsKey("a4"));
        assertTrue(a.containsKey("a5"));
        assertTrue(a.containsKey("a9"));
        assertFalse(b.containsKey("b1"));
        assertTrue(b.containsKey("b2"));
        assertTrue(b.containsKey("b3"));
        assertEquals(List.of("a", "b"), List.copyOf(reg.snapshot().keySet()));
        assertSame(a, reg.get("a"));
        assertNull(reg.get("missing"));
    }

    @Test
    void trimAllToFractionClampsOutOfRangeFractions() {
        var reg = new CacheRegistry();
        var a = filled(reg, "a", 10, 4);

        reg.trimAllToFraction(2.0); // clamped to 1.0: budget 10, nothing evicted
        assertEquals(4, a.size());

        reg.trimAllToFraction(-1.0); // clamped to 0.0: empties
        assertEquals(0, a.size());
        assertEquals(0, reg.totalWeight());
    }

    @Test
    void trimToTotalBudgetShrinksProportionallyToFit() {
        var reg = new CacheRegistry();
        var a = filled(reg, "a", 100, 80);
        var b = filled(reg, "b", 100, 20);
        assertEquals(100, reg.totalWeight());

        reg.trimToTotalBudget(50);

        // Largest cache shrinks most: both keep half their current weight.
        assertEquals(40, a.size());
        assertEquals(10, b.size());
        assertEquals(50, reg.totalWeight());
        assertFalse(a.containsKey("a39"));
        assertTrue(a.containsKey("a40"));
        assertTrue(a.containsKey("a79"));
        assertFalse(b.containsKey("b9"));
        assertTrue(b.containsKey("b10"));
        assertTrue(b.containsKey("b19"));

        reg.trimToTotalBudget(0);
        assertEquals(0, reg.totalWeight());
    }

    @Test
    void trimToTotalBudgetIsNoOpWhenAlreadyWithinBudget() {
        var reg = new CacheRegistry();
        var a = filled(reg, "a", 10, 3);
        var b = filled(reg, "b", 10, 2);

        reg.trimToTotalBudget(5); // exactly at budget
        assertEquals(3, a.size());
        assertEquals(2, b.size());

        reg.trimToTotalBudget(1_000);
        assertEquals(5, reg.totalWeight());

        // Empty registry: every trim path is a safe no-op.
        var empty = new CacheRegistry();
        assertDoesNotThrow(() -> empty.trimToTotalBudget(0));
        assertDoesNotThrow(() -> empty.trimAllToFraction(0.0));
        assertDoesNotThrow(empty::clearSoftCaches);
        assertEquals(0, empty.totalWeight());
        assertTrue(empty.names().isEmpty());
    }

    @Test
    void clearSoftCachesAndUnregisterScopeTrimming() {
        var reg = new CacheRegistry();
        var a = filled(reg, "a", 10, 3);
        var b = filled(reg, "b", 10, 3);

        assertTrue(reg.unregister("a"));
        reg.trimAllToFraction(0.0);
        assertEquals(0, b.size());
        assertEquals(3, a.size(), "unregistered cache must not be trimmed");

        filled(reg, "b", 10, 2); // re-register b under the same name
        reg.clearSoftCaches();
        assertEquals(0, reg.totalWeight());
        assertEquals(3, a.size(), "unregistered cache must not be cleared");
    }
}
