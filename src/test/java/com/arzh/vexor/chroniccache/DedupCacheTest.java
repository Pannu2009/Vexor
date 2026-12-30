package com.arzh.vexor.chroniccache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deduplication: equal immutable values collapse to one canonical instance,
 * tables stay bounded, and weak retention means the cache alone never pins
 * data after its real owners drop it.
 */
@Timeout(60)
class DedupCacheTest {

    /** Content key around an array, the shape/vertex-data pattern. */
    private record IntData(int[] data) {
        @Override
        public boolean equals(Object other) {
            return other instanceof IntData that
                    && java.util.Arrays.equals(data, that.data);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(data);
        }
    }

    @Test
    void equalValuesCollapseToOneInstance() {
        var dedup = new DedupCache<String>(16);
        String a = dedup.intern(new String("variant"));
        assertSame(a, dedup.intern(new String("variant")));
        assertSame(a, dedup.intern(a));
        assertEquals(1, dedup.size());
        assertEquals(2, dedup.dedupedCount());
        assertEquals(0, dedup.passedThroughCount());
        assertThrows(NullPointerException.class, () -> dedup.intern(null));
        assertThrows(IllegalArgumentException.class, () -> new DedupCache<String>(0));
    }

    @Test
    void boundPassesThroughInsteadOfGrowing() {
        var dedup = new DedupCache<String>(2);
        String a = dedup.intern(new String("a"));
        dedup.intern(new String("b"));
        String c = new String("c");
        assertSame(c, dedup.intern(c), "at bound: returned unstored, still correct");
        assertEquals(2, dedup.size());
        assertEquals(1, dedup.passedThroughCount());
        // Already-canonical values still dedup while the table is full.
        assertSame(a, dedup.intern(new String("a")));

        dedup.clear();
        assertEquals(0, dedup.size());
        assertSame(c, dedup.intern(c), "after clear the value can become canonical");
    }

    @Test
    void trimAndRegistryIntegration() {
        var reg = new CacheRegistry();
        var dedup = reg.register(new DedupCache<String>("variants", 10));
        List<String> held = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            held.add(dedup.intern(new String("v" + i)));
        }
        assertEquals(10, reg.totalWeight());
        assertEquals(10, dedup.metrics().entries());
        assertEquals(10, dedup.metrics().maxEntries());

        reg.trimAllToFraction(0.5);
        assertEquals(5, dedup.size());
        // Instances handed out before the trim stay valid and usable.
        assertEquals("v0", held.get(0));

        reg.trimAllToFraction(0.0);
        assertEquals(0, dedup.size());
        // A trimmed value may become a fresh canonical instance.
        assertEquals("v0", dedup.intern(new String("v0")));
        assertEquals(1, dedup.size());

        reg.clearSoftCaches();
        assertEquals(0, dedup.size());
    }

    @Test
    void canonicalMapSharesContentKeyedArrays() {
        var map = new WeakCanonicalMap<IntData, int[]>(16);
        int[] first = {1, 2, 3};
        int[] duplicate = {1, 2, 3};
        assertSame(first, map.putIfAbsentCanonical(new IntData(first), first));
        assertSame(first, map.putIfAbsentCanonical(new IntData(duplicate), duplicate),
                "equal vertex data must point at the one shared array");
        assertEquals(1, map.size());
        assertEquals(1, map.hitCount());

        int[] other = {4, 5};
        AtomicInteger factoryRuns = new AtomicInteger();
        int[] created = map.canonicalize(new IntData(other), () -> {
            factoryRuns.incrementAndGet();
            return other;
        });
        assertSame(other, created);
        assertSame(other, map.canonicalize(new IntData(new int[]{4, 5}), () -> {
            factoryRuns.incrementAndGet();
            return new int[]{4, 5};
        }), "factory must not run when a canonical value exists");
        assertEquals(1, factoryRuns.get());
        assertNull(map.get(new IntData(new int[]{9})));
    }

    @Test
    void canonicalMapBoundAndTrim() {
        var map = new WeakCanonicalMap<String, String>(2);
        List<String> held = new ArrayList<>();
        held.add(map.canonicalize("a", () -> new String("A")));
        held.add(map.canonicalize("b", () -> new String("B")));
        String c = map.canonicalize("c", () -> new String("C"));
        assertEquals("C", c);
        assertEquals(2, map.size(), "bound holds; third value passed through");
        assertEquals(1, map.passedThroughCount());
        assertNull(map.get("c"));

        map.trimToFraction(0.5);
        assertEquals(1, map.size());
        map.trimToFraction(2.0); // clamped to 1.0, no-op
        assertEquals(1, map.size());
        map.clear();
        assertEquals(0, map.size());
        assertEquals(2, held.size());
    }

    @Test
    void concurrentInterningYieldsOneInstanceAndRespectsBound() throws Exception {
        var dedup = new DedupCache<String>(64);
        int threads = 8;
        int perThread = 2_000;
        var pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<List<String>>> tasks = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                tasks.add(() -> {
                    List<String> out = new ArrayList<>(perThread);
                    for (int i = 0; i < perThread; i++) {
                        // 32 distinct values, all under the bound.
                        out.add(dedup.intern(new String("k" + (i % 32))));
                    }
                    return out;
                });
            }
            List<Future<List<String>>> results = pool.invokeAll(tasks);
            String[] canonical = new String[32];
            for (Future<List<String>> result : results) {
                List<String> out = result.get();
                for (int i = 0; i < perThread; i++) {
                    int slot = i % 32;
                    if (canonical[slot] == null) {
                        canonical[slot] = out.get(i);
                    }
                    assertSame(canonical[slot], out.get(i),
                            "every thread must observe the one canonical instance");
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(32, dedup.size());

        // Distinct-value flood from many threads never exceeds the bound.
        var bounded = new DedupCache<String>(16);
        List<String> held = new ArrayList<>();
        pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<List<String>>> tasks = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                int base = t * 1_000;
                tasks.add(() -> {
                    List<String> out = new ArrayList<>();
                    for (int i = 0; i < 1_000; i++) {
                        out.add(bounded.intern(new String("d" + (base + i))));
                    }
                    return out;
                });
            }
            for (Future<List<String>> result : pool.invokeAll(tasks)) {
                held.addAll(result.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertTrue(bounded.size() <= 16, "size " + bounded.size() + " exceeded bound");
        assertEquals(threads * 1_000, held.size());
    }

    @Test
    void weakRetentionReleasesDroppedValues() {
        var dedup = new DedupCache<String>(16);
        internAndDrop(dedup);
        // The cache must not pin the value: after GC pressure the entry is
        // expunged. Retry loop because GC timing is not deterministic.
        boolean released = false;
        for (int attempt = 0; attempt < 50 && !released; attempt++) {
            System.gc();
            byte[] pressure = new byte[1024 * 1024];
            assertEquals(1024 * 1024, pressure.length);
            released = dedup.size() == 0;
        }
        assertTrue(released, "dropped canonical value was still pinned by the cache");
    }

    private static void internAndDrop(DedupCache<String> dedup) {
        String value = dedup.intern(new String("dropped-variant"));
        assertEquals("dropped-variant", value);
        assertEquals(1, dedup.size());
        // value goes out of scope here; nothing else holds it.
    }
}
