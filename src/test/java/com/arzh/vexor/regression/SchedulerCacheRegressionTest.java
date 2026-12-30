package com.arzh.vexor.regression;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
// Lane2 prototype: dependency-free unit checks for Vexor 26.27 pure-Java
// scheduler/cache classes. No JUnit, no Minecraft, no RxJava.
// Compile (JDK 21) against the shared tree, see README.md in this folder.
import com.arzh.vexor.chronicbrain.*;
import com.arzh.vexor.chroniccache.*;
import com.arzh.vexor.chroniccompact.*;
import com.arzh.vexor.chroniccore.*;
import com.arzh.vexor.chronicload.*;
import com.arzh.vexor.chronicstream.*;
import com.arzh.vexor.chronicx.host.core.*;
import com.arzh.vexor.taskflow.executor.*;
import com.arzh.vexor.taskflow.structs.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class SchedulerCacheRegressionTest {
    static int passed, failed; static final java.util.List<String> failures=new java.util.ArrayList<>();
    static String group = "";

    static void group(String g) { group = g; }
    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; failures.add(group + ": " + name); System.out.println("FAIL " + group + ": " + name); }
    }
    static void eq(String name, Object exp, Object act) {
        check(name + " exp=" + exp + " act=" + act, Objects.equals(exp, act));
    }
    static void throws_(String name, Class<? extends Throwable> type, Runnable r) {
        try { r.run(); check(name + " (no throw)", false); }
        catch (Throwable t) { check(name + " threw " + t, type.isInstance(t)); }
    }

    @Test void schedulerCacheBrainMeshQueue() throws Exception {
        chronicLoad(); chronicStream(); chronicCache(); chronicCompact();
        chronicBrain(); meshQueue(); taskflow();
        assertEquals(0, failed, "passed=" + passed + " failures=" + failures);
    }

    static void chronicLoad() {
        group("chronicload.BoundedLoadScheduler");
        throws_("capacity 0", IllegalArgumentException.class, () -> new BoundedLoadScheduler<String, Integer>(0, 1));
        throws_("batchSize 0", IllegalArgumentException.class, () -> new BoundedLoadScheduler<String, Integer>(1, 0));
        var s = new BoundedLoadScheduler<String, Integer>(2, 1);
        AtomicInteger runs = new AtomicInteger();
        var a = s.submit("a", () -> { runs.incrementAndGet(); return 1; });
        check("dedup same handle", s.submit("a", () -> 99) == a);
        var b = s.submit("b", () -> 2);
        check("dedup while full ok", s.submit("a", () -> 3) == a);
        throws_("full rejects new key", LoadRejectedException.class, () -> s.submit("c", () -> 3));
        eq("pump(1) FIFO runs 1", 1, s.pump(1));
        eq("a done value", Optional.of(1), a.value());
        eq("loader ran once", 1, runs.get());
        eq("b still queued", LoadState.QUEUED, b.state());
        check("cancel queued", s.cancel("b"));
        check("cancel done false", !s.cancel("a"));
        check("cancel unknown false", !s.cancel("zz"));
        var b2 = s.submit("b", () -> 22);           // cancelled key resubmittable
        check("resubmit new handle", b2 != b);
        eq("drain", 1, s.drain());
        eq("b2 value", Optional.of(22), b2.value());
        check("forget terminal", s.forget("a"));
        check("forget unknown false", !s.forget("a"));
        var st = s.stats();
        eq("stats rejected", 1L, st.rejected());
        eq("stats cancelled", 1L, st.cancelled());
        eq("stats peakQueued", 2, st.peakQueued());

        var s2 = new BoundedLoadScheduler<String, Integer>(4, 2);
        var bad = s2.submit("bad", () -> { throw new IllegalStateException("x"); });
        var good = s2.submit("good", () -> 7);
        eq("failure does not abort pump", 2, s2.pump(10));
        eq("bad FAILED", LoadState.FAILED, bad.state());
        check("bad error kept", bad.error().isPresent());
        eq("good DONE", LoadState.DONE, good.state());
        eq("drain empty after failures", 0, s2.drain());
        s2.submit("bad", () -> 5);
        eq("retry drains", 1, s2.drain());
        throws_("pump(0)", IllegalArgumentException.class, () -> s2.pump(0));
        eq("runNextBatch empty = 0, no batch counted", 0,
                new BoundedLoadScheduler<String, Integer>(1, 1).runNextBatch());

        var s3 = new BoundedLoadScheduler<String, Integer>(2, 1);
        throws_("submitBatch partial: 3rd rejects", LoadRejectedException.class,
                () -> s3.submitBatch(new LinkedHashMap<>(Map.of("x", () -> 1, "y", () -> 2, "z", () -> 3))));
        eq("submitBatch partial keeps first 2 queued", 2, s3.queued());
        eq("cancelAllQueued count", 2, s3.cancelAllQueued());

        group("chronicload.PhaseScope");
        List<String> order = new ArrayList<>();
        var scope = new PhaseScope("p");
        scope.onRelease(() -> order.add("first"));
        scope.onRelease(() -> order.add("second"));
        scope.close(); scope.close();               // idempotent
        eq("reverse release order", List.of("second", "first"), order);
        scope.onRelease(() -> order.add("late"));   // closed: runs now
        eq("release after close runs now", 3, order.size());
        var scope2 = new PhaseScope("q");
        scope2.onRelease(() -> { throw new RuntimeException("e1"); });
        scope2.onRelease(() -> { throw new RuntimeException("e2"); });
        try { scope2.close(); check("close rethrows", false); }
        catch (RuntimeException e) {
            eq("first failure is last-registered (reverse)", "e2", e.getMessage());
            eq("later failure suppressed", 1, e.getSuppressed().length);
        }
        check("LoadState terminal", LoadState.DONE.isTerminal() && !LoadState.RUNNING.isTerminal());
    }

    static void chronicStream() {
        group("chronicstream.ChronicStream");
        throws_("capacity 0", IllegalArgumentException.class, () -> new ChronicStream<String, String>(0));
        List<String> released = new ArrayList<>();
        var cs = new ChronicStream<String, String>(4, v -> 10L, released::add);
        var low = cs.demand("low", DemandPriority.LOW, () -> "L");
        cs.demand("norm", DemandPriority.NORMAL, () -> "N");
        var crit = cs.demand("crit", DemandPriority.CRITICAL, () -> "C");
        check("valueOr placeholder while queued", "ph".equals(low.valueOr("ph")));
        eq("pump 1 = highest priority", 1, cs.pump(1));
        check("crit ready first", crit.isReady());
        check("low not ready", !low.isReady());
        check("dedup upgrade same handle",
                cs.demand("low", DemandPriority.HIGH, () -> "other") == low);
        eq("priority upgraded", DemandPriority.HIGH, low.priority());
        eq("queued still 2", 2, cs.queued());
        cs.pump(10);
        eq("original loader wins on dedup", Optional.of("L"), low.value());
        eq("residentBytes 3x10", 30L, cs.residentBytes());

        // backpressure + displacement
        var cs2 = new ChronicStream<String, String>(2);
        cs2.demand("n", DemandPriority.NORMAL, () -> "n");
        var victim = cs2.demand("p", DemandPriority.PREFETCH, () -> "p");
        throws_("full + equal priority rejects", BackpressureException.class,
                () -> cs2.demand("x", DemandPriority.PREFETCH, () -> "x"));
        cs2.demand("urgent", DemandPriority.CRITICAL, () -> "u");
        eq("lowest displaced/cancelled", StreamState.CANCELLED, victim.state());
        eq("stats displaced", 1L, cs2.stats().displaced());
        eq("stats rejected", 1L, cs2.stats().rejected());

        // generation cancel
        var cs3 = new ChronicStream<String, String>(8);
        cs3.demand("old", DemandPriority.NORMAL, 1L, () -> "o");
        cs3.demand("new", DemandPriority.NORMAL, 2L, () -> "n");
        eq("cancelObsolete(2) drops gen<2", 1, cs3.cancelObsolete(2L));
        eq("one left queued", 1, cs3.queued());
        check("cancel ready/unknown false", !cs3.cancel("nope"));

        // refcount + evict + LRU budget
        var cs4 = new ChronicStream<String, String>(8, v -> 10L, released::add);
        cs4.demand("a", DemandPriority.NORMAL, () -> "A");
        cs4.demand("b", DemandPriority.NORMAL, () -> "B");
        cs4.demand("c", DemandPriority.NORMAL, () -> "C");
        cs4.pump(10);
        check("acquire ready", cs4.acquire("a"));
        check("evict refused while referenced", !cs4.evict("a"));
        eq("release to 0", 0, cs4.release("a"));
        eq("release unknown = -1", -1, cs4.release("nope"));
        cs4.demand("a", DemandPriority.NORMAL, () -> "A2"); // READY dedup touches LRU
        eq("evictToBudget frees b+c (LRU)", 20L, cs4.evictToBudget(10L));
        eq("resident after budget", 10L, cs4.residentBytes());
        check("releaser called for B,C", released.containsAll(List.of("B", "C")));
        check("evict a now ok", cs4.evict("a"));
        var aAgain = cs4.demand("a", DemandPriority.NORMAL, () -> "A3");
        cs4.pump(1);
        eq("re-demand after evict reloads", Optional.of("A3"), aAgain.value());

        var cs5 = new ChronicStream<String, String>(2);
        var f = cs5.demand("f", DemandPriority.NORMAL,
                () -> { throw new RuntimeException("boom"); });
        cs5.pump(1);
        eq("failed state", StreamState.FAILED, f.state());
        check("error kept", f.error().isPresent());
        cs5.demand("f", DemandPriority.NORMAL, () -> "ok");
        cs5.pump(1);
        eq("failed retry succeeds", Optional.of("ok"), f.value());
        throws_("evictToBudget(-1)", IllegalArgumentException.class, () -> cs5.evictToBudget(-1));
        eq("DemandPriority ranks", 4, DemandPriority.CRITICAL.rank());
    }

    static void chronicCache() throws Exception {
        group("chroniccache.WeightedCache");
        throws_("maxWeight 0", IllegalArgumentException.class,
                () -> new WeightedCache<String, String>("c", 0, 1, (k, v) -> 1L));
        var c = new WeightedCache<String, String>("c", 3, 10, (k, v) -> (long) v.length());
        List<String> evicted = new ArrayList<>();
        c.setEvictionListener((k, v) -> evicted.add(k));
        c.put("a", "1"); c.put("b", "1"); c.put("c", "1");
        eq("get a (touch)", "1", c.get("a"));
        c.put("d", "1");                              // over weight: evict LRU = b
        check("LRU evicted b, kept touched a", c.get("b") == null && c.get("a") != null);
        eq("eviction listener saw b", List.of("b"), evicted);
        check("oversize entry refused", !c.put("big", "1234"));
        check("oversize not stored", c.get("big") == null);
        c.put("a", "12");                             // replace: weight 1->2, evicts c (LRU)
        eq("replace adjusts weight", 3L, c.currentWeight());
        check("replace evicted next LRU", c.get("c") == null);
        AtomicInteger computes = new AtomicInteger();
        eq("getOrCompute computes", "v", c.getOrCompute("k", k -> { computes.incrementAndGet(); return "v"; }));
        eq("getOrCompute cached", "v", c.getOrCompute("k", k -> { computes.incrementAndGet(); return "w"; }));
        eq("computed once", 1, computes.get());
        throws_("loader null", NullPointerException.class, () -> c.getOrCompute("n", k -> null));
        var m = c.metrics();
        check("metrics hits>0 misses>0", m.hits() > 0 && m.misses() > 0);
        check("hitRate in (0,1)", m.hitRate() > 0 && m.hitRate() < 1);
        c.trimToFraction(0.0);
        eq("trim to 0 empties", 0, c.size());
        eq("trim clamped >1 keeps", 0, c.size());
        c.put("x", "1"); c.clearSoftCaches();
        eq("clearSoft empties", 0, c.size());
        eq("purgeExpired no-TTL = 0", 0, c.purgeExpired());
        eq("remove missing null", null, c.remove("x"));

        var ttl = new WeightedCache<String, String>("ttl", 10, 10, 1L, (k, v) -> 1L);
        ttl.put("t", "1");
        Thread.sleep(10);                             // no clock injection: sleep-based
        check("TTL expired get = null", ttl.get("t") == null);
        eq("expiration counted", 1L, ttl.metrics().expirations());

        group("chroniccache.SegmentedCache/Dedup/Registry");
        var seg = new SegmentedCache<String, String>("s", 10, 10, 0.5, (k, v) -> 1L);
        seg.put("hot", "1");
        eq("first get promotes", "1", seg.get("hot"));
        for (int i = 0; i < 6; i++) seg.put("cold" + i, "1"); // probation cap 5
        eq("promoted entry survives probation churn", "1", seg.get("hot"));
        check("oldest cold evicted", seg.get("cold0") == null);
        throws_("protectedFraction 1", IllegalArgumentException.class,
                () -> new SegmentedCache<String, String>("s", 10, 10, 1.0, (k, v) -> 1L));

        var dedup = new DedupCache<String>(1);
        String a1 = dedup.intern(new String("a"));
        check("intern canonical identity", dedup.intern(new String("a")) == a1);
        dedup.intern(new String("b"));               // at bound: passthrough
        eq("bound size stays 1", 1, dedup.size());
        eq("passedThrough counted", 1L, dedup.passedThroughCount());
        dedup.clear(); eq("clear", 0, dedup.size());

        var reg = new CacheRegistry();
        var c1 = reg.register(WeightedCache.entryCounted("one", 10));
        c1.put("a", "1"); c1.put("b", "1");
        var c2 = reg.register(WeightedCache.entryCounted("two", 10));
        c2.put("a", "1");
        eq("totalWeight", 3L, reg.totalWeight());
        reg.register(WeightedCache.entryCounted("one", 10)); // replace same name
        eq("re-register replaces", 1L, reg.totalWeight());
        eq("names", List.of("one", "two"), reg.names());
        reg.trimAllToFraction(0.0);
        eq("trimAllToFraction(0)", 0L, reg.totalWeight());
        check("unregister", reg.unregister("one"));
        check("summary mentions cache", reg.summary().contains("two:"));
        eq("CacheMetrics empty hitRate", 0.0, new CacheMetrics(0,0,0,0,0,0,0,0,0).hitRate());
    }

    static void chronicCompact() {
        group("chroniccompact");
        var map = new IntIntMap();
        eq("get default", -1, map.get(7, -1));
        eq("put absent returns def", -1, map.put(7, 70, -1));
        eq("put overwrite returns old", 70, map.put(7, 71, -1));
        eq("addTo", 76, map.addTo(7, 5, -1));
        eq("addTo absent starts at def+delta", 3, map.addTo(8, 3, 0));
        for (int i = 0; i < 5000; i++) map.put(i - 2500, i, -1); // growth+negatives
        boolean allOk = true;
        for (int i = 0; i < 5000; i++) allOk &= map.get(i - 2500, -1) == i;
        check("5000 entries survive rehash", allOk);
        check("remove", map.remove(0) && !map.containsKey(0) && !map.remove(0));
        map.put(0, 42, -1);
        eq("reinsert after tombstone", 42, map.get(0, -1));
        AtomicInteger seen = new AtomicInteger();
        map.forEach((k, v) -> seen.incrementAndGet());
        eq("forEach visits size", map.size(), seen.get());
        map.clear(); check("clear empty", map.isEmpty());

        var set = new IntSet();
        check("add new", set.add(Integer.MIN_VALUE));
        check("add dup false", !set.add(Integer.MIN_VALUE));
        for (int i = 0; i < 2000; i++) set.add(i);
        eq("set size", 2001, set.size());
        eq("toArray length", 2001, set.toArray().length);

        var list = new IntArrayList(0);
        list.addAll(new int[]{3, 1, 2});
        list.sort();
        eq("sort+toArray", "[1, 2, 3]", Arrays.toString(list.toArray()));
        eq("swapRemove returns value", 1, list.swapRemove(0));
        eq("swapRemove moved last", 3, list.get(0));
        throws_("get OOB", IndexOutOfBoundsException.class, () -> list.get(5));
        var longs = new LongArrayList();
        longs.add(Long.MAX_VALUE); eq("long list", Long.MAX_VALUE, longs.removeLast());
        throws_("removeLast empty", IndexOutOfBoundsException.class, longs::removeLast);

        long p = PackedPos.pack(-33_554_432, -2048, 33_554_431);
        check("PackedPos extremes roundtrip",
                PackedPos.x(p) == -33_554_432 && PackedPos.y(p) == -2048 && PackedPos.z(p) == 33_554_431);
        throws_("PackedPos x out of range", IllegalArgumentException.class,
                () -> PackedPos.pack(33_554_432, 0, 0));
        throws_("PackedPos y out of range", IllegalArgumentException.class,
                () -> PackedPos.pack(0, 2048, 0));
        long neg = PackedPos.pack(-1, -1, -1);
        long sec = PackedPos.sectionOf(neg);
        check("sectionOf(-1,-1,-1) = (-1,-1,-1)",
                PackedPos.x(sec) == -1 && PackedPos.y(sec) == -1 && PackedPos.z(sec) == -1);
        eq("offset", PackedPos.pack(1, 2, 3),
                PackedPos.offset(PackedPos.pack(0, 0, 0), 1, 2, 3));

        int w = PackedFlags.set(0, 31, true);
        check("flag bit31", PackedFlags.get(w, 31) && w == Integer.MIN_VALUE);
        check("flag bit63", PackedFlags.get(PackedFlags.set(0L, 63, true), 63));
        eq("field/withField roundtrip", 0xABCL,
                PackedFlags.field(PackedFlags.withField(0L, 8, 12, 0xABC), 8, 12));
        throws_("field value overflow", IllegalArgumentException.class,
                () -> PackedFlags.withField(0L, 0, 4, 16));
        throws_("bit out of range", IllegalArgumentException.class,
                () -> PackedFlags.get(0, 32));

        int[] consumed = new int[1];
        for (long v : new long[]{0, 1, 127, 128, 300, Long.MAX_VALUE, -1L}) {
            byte[] buf = new byte[10];
            int n = VarintCodec.writeUnsigned(buf, 0, v);
            eq("varint len " + v, VarintCodec.encodedLength(v), n);
            eq("varint roundtrip " + v, v, VarintCodec.readUnsigned(buf, 0, consumed));
            eq("varint consumed " + v, n, consumed[0]);
        }
        throws_("truncated varint", IllegalArgumentException.class,
                () -> VarintCodec.readUnsigned(new byte[]{(byte) 0x80}, 0, null));
        for (long v : new long[]{0, -1, 1, Long.MIN_VALUE, Long.MAX_VALUE})
            eq("zigzag " + v, v, VarintCodec.zigzagDecode(VarintCodec.zigzagEncode(v)));
        int[] deltas = {0, 5, -3, 1000, Integer.MIN_VALUE, Integer.MAX_VALUE, 7};
        check("delta roundtrip", Arrays.equals(deltas,
                VarintCodec.decodeDeltas(VarintCodec.encodeDeltas(deltas), deltas.length)));

        var interner = new IdInterner<String>();
        eq("first id 0", 0, interner.intern("a"));
        eq("equal value same id", 0, interner.intern(new String("a")));
        eq("idOf unknown -1", -1, interner.idOf("zz"));
        eq("value(0)", "a", interner.value(0));
        throws_("value OOB", IndexOutOfBoundsException.class, () -> interner.value(9));
        interner.clear(); eq("ids reuse after clear", 0, interner.intern("b"));

        var store = new SectionStore();
        int r0 = store.add(10, 3, 15, SectionStore.FLAG_DIRTY);
        int r1 = store.add(11, 4, 0, SectionStore.FLAG_LOADED);
        check("hasFlag", store.hasFlag(r0, SectionStore.FLAG_DIRTY));
        store.setFlag(r0, SectionStore.FLAG_TICKING, true);
        check("setFlag", store.hasFlag(r0, SectionStore.FLAG_TICKING));
        throws_("light > 15", IllegalArgumentException.class, () -> store.add(1, 1, 16, 0));
        store.swapRemove(r0);
        eq("swapRemove moved last row", 11, store.stateId(0));
        eq("size after swapRemove", 1, store.size());
        check("retainedBytes > 0", store.retainedBytes() > 0);
        eq("r1 was 1", 1, r1);

        var scratch = ScratchBuffers.current();
        check("scratch same thread same instance", scratch == ScratchBuffers.current());
        check("scratch grows", scratch.ints(5000).length >= 5000);
        scratch.ints(4)[0] = 9;
        eq("intsZeroed zeroes", 0, scratch.intsZeroed(4)[0]);
        scratch.releaseOversized(16, 16);
        check("releaseOversized shrinks", scratch.ints(1).length <= 16);
        eq("SharedEmpties", 0, SharedEmpties.INTS.length + SharedEmpties.OBJECTS.length);
    }

    static MetricsSnapshot snap(long heapUsed, long heapMax) {
        return MetricsSnapshot.builder(0).heap(heapUsed, heapMax).build();
    }

    static void chronicBrain() {
        group("chronicbrain/chroniccore");
        var d = BrainConfig.defaults();
        check("defaults observe-only balanced",
                d.observeOnly() && d.aggressiveness() == Aggressiveness.BALANCED && d.dwellMs() == 5000);
        var clamped = new BrainConfig(true, null, -5, false, 1, 999_999, 1);
        check("config clamps + null aggressiveness",
                clamped.aggressiveness() == Aggressiveness.BALANCED && clamped.heapBudgetMb() == 0
                        && clamped.sampleIntervalMs() == 50 && clamped.dwellMs() == 60_000
                        && clamped.summaryIntervalMs() == 1000);
        eq("parse lower", Aggressiveness.SURVIVAL, Aggressiveness.parse(" survival "));
        eq("parse junk -> BALANCED", Aggressiveness.BALANCED, Aggressiveness.parse("junk"));
        eq("parse null -> BALANCED", Aggressiveness.BALANCED, Aggressiveness.parse(null));
        check("shift direction GENTLE later, SURVIVAL earlier",
                Aggressiveness.GENTLE.thresholdShift() == 7
                        && Aggressiveness.SURVIVAL.thresholdShift() == -7);

        eq("forScore 54", PressureState.NORMAL, PressureState.forScore(54, 0));
        eq("forScore 55", PressureState.WATCH, PressureState.forScore(55, 0));
        eq("forScore 94", PressureState.CRITICAL, PressureState.forScore(94, 0));
        eq("forScore 95", PressureState.EMERGENCY, PressureState.forScore(95, 0));
        eq("forScore clamp high", PressureState.EMERGENCY, PressureState.forScore(10_000, 0));
        eq("exit hysteresis WATCH", 45, PressureState.WATCH.exitScore(0));
        check("up/down saturate", PressureState.EMERGENCY.up() == PressureState.EMERGENCY
                && PressureState.NORMAL.down() == PressureState.NORMAL);

        var m = new PressureStateMachine(Aggressiveness.BALANCED, 5000);
        check("first sample jumps immediately",
                m.update(70, 0).map(t -> t.to() == PressureState.PRESSURE).orElse(false));
        check("dwell blocks escalation", m.update(90, 1000).isEmpty());
        check("EMERGENCY bypasses dwell",
                m.update(99, 1000).map(t -> t.to() == PressureState.EMERGENCY).orElse(false));
        check("dwell blocks step-down", m.update(0, 2000).isEmpty());
        check("step down ONE state only",
                m.update(0, 6000).map(t -> t.to() == PressureState.CRITICAL).orElse(false));
        var m2 = new PressureStateMachine(Aggressiveness.BALANCED, 0);
        m2.update(70, 0);
        check("hysteresis: 60 stays PRESSURE (exit=60)", m2.update(60, 1).isEmpty());
        check("59 steps to WATCH",
                m2.update(59, 2).map(t -> t.to() == PressureState.WATCH).orElse(false));
        m2.reset(10);
        eq("reset NORMAL", PressureState.NORMAL, m2.state());

        eq("score all-unknown = 0", 0, PressureScore.compute(MetricsSnapshot.builder(0).build()));
        eq("score heap-only danger renormalised = 100", 100, PressureScore.compute(snap(100, 100)));
        eq("score heap calm = 0", 0, PressureScore.compute(snap(10, 100)));
        eq("score heap midpoint ~50", 50, PressureScore.compute(snap(785, 1000)));
        var allDanger = MetricsSnapshot.builder(0).heap(100, 100).oldGen(100, 100)
                .gc(250, 1, 1000).allocRateBytesPerSec(300.0 * 1_048_576)
                .frameP95Ms(120).meshingQueueDepth(600).build();
        eq("score all danger = 100", 100, PressureScore.compute(allDanger));
        check("breakdown unknown = NaN",
                Double.isNaN(PressureScore.breakdown(snap(50, 100)).queue()));
        var norm = MetricsSnapshot.builder(0).heap(-1, -1)
                .allocRateBytesPerSec(Double.NaN).oldGen(5, -1).build();
        check("snapshot normalises unknowns",
                norm.heapUsedBytes() == 0 && !norm.hasAllocRate() && !norm.hasOldGen()
                        && Double.isNaN(norm.heapRatio()));

        // ChronicBrain with scripted source + fake trimmer
        List<Double> trims = new ArrayList<>();
        AtomicInteger clears = new AtomicInteger();
        MemoryTrimmer trimmer = new MemoryTrimmer() {
            public void trimToFraction(double f) { trims.add(f); }
            public void clearSoftCaches() { clears.incrementAndGet(); }
        };
        var observe = ChronicBrain.builder(BrainConfig.defaults(), now -> snap(100, 100))
                .trimmer(trimmer).build(); observe.start();
        check("observe tick transitions", observe.tick(0).isPresent());
        eq("observe reaches EMERGENCY", PressureState.EMERGENCY, observe.state());
        check("observe-only dispatches NO actions", trims.isEmpty() && clears.get() == 0);
        eq("history recorded", 1, observe.history().size());
        eq("peakScore", 100, observe.peakScore());

        var activeCfg = new BrainConfig(true, Aggressiveness.BALANCED, 0, false, 250, 0, 60_000);
        List<String> heard = new ArrayList<>();
        var active = ChronicBrain.builder(activeCfg, now -> snap(100, 100))
                .trimmer(trimmer)
                .listener((from, to, s, score) -> { throw new RuntimeException("listener"); })
                .listener((from, to, s, score) -> heard.add(from + "->" + to))
                .build(); active.start();
        active.tick(0);
        eq("EMERGENCY clears soft caches", 1, clears.get());
        eq("throwing listener isolated, next still called",
                List.of("NORMAL->EMERGENCY"), heard);

        AtomicInteger samples = new AtomicInteger();
        var disabledCfg = new BrainConfig(false, Aggressiveness.BALANCED, 0, true, 250, 0, 60_000);
        var disabled = ChronicBrain.builder(disabledCfg,
                now -> { samples.incrementAndGet(); return snap(100, 100); }).build(); disabled.start();
        check("disabled config tick no-op", disabled.tick(0).isEmpty() && samples.get() == 0);

        var broken = ChronicBrain.builder(activeCfg,
                now -> { throw new RuntimeException("source down"); }).trimmer(trimmer).build(); broken.start();
        broken.tick(0);
        check("fail-open disables brain", broken.isDisabled());
        eq("fail-open state NORMAL", PressureState.NORMAL, broken.state());
        check("disabled brain stays no-op", broken.tick(1000).isEmpty());

        var sampler = new PressureSampler(HostSignals.NONE);
        var sample = sampler.sample(123L);
        check("PressureSampler shape (env-dependent values)",
                sample.timestampMs() == 123L && sample.heapMaxBytes() > 0);
    }

    static void meshQueue() {
        group("chronicx.host.core");
        eq("ofBlock negative", new SectionKey(-1, -1, -2), SectionKey.ofBlock(-1, -16, -17));
        eq("origin", -16, new SectionKey(-1, 0, 0).originBlockX());
        eq("chebyshev", 3, new SectionKey(0, 0, 0).chebyshevDistanceTo(new SectionKey(1, -3, 2)));
        check("compareTo order", new SectionKey(0, 0, 1).compareTo(new SectionKey(0, 1, 0)) < 0);

        var q = new MeshRequestQueue(2);
        throws_("capacity 0", IllegalArgumentException.class, () -> new MeshRequestQueue(0));
        check("offer far", q.offer(new SectionKey(5, 0, 0), 1, 100.0));
        check("offer near", q.offer(new SectionKey(1, 0, 0), 1, 10.0));
        check("equal generation re-offer ignored", !q.offer(new SectionKey(1, 0, 0), 1, 1.0));
        check("full: worse offer evicts itself", !q.offer(new SectionKey(9, 0, 0), 1, 999.0));
        check("worse not contained", !q.contains(new SectionKey(9, 0, 0)));
        check("full: better offer evicts worst", q.offer(new SectionKey(2, 0, 0), 1, 50.0));
        check("worst evicted", !q.contains(new SectionKey(5, 0, 0)));
        check("newer generation replaces", q.offer(new SectionKey(1, 0, 0), 2, 60.0));
        eq("poll lowest priority first", new SectionKey(2, 0, 0), q.poll().key());
        eq("poll replaced request gen", 2L, q.poll().generation());
        check("poll empty null", q.poll() == null);
        q.offer(new SectionKey(0, 0, 0), 1, 1.0);
        check("remove", q.remove(new SectionKey(0, 0, 0)) && !q.remove(new SectionKey(0, 0, 0)));

        var key = new SectionKey(1, 0, 0); // centre (24,8,8), cam (8,8,8): distSq 256
        eq("priorityFor facing = 128", 128.0,
                MeshRequestQueue.priorityFor(key, 8, 8, 8, 1, 0, 0));
        eq("priorityFor behind = 384", 384.0,
                MeshRequestQueue.priorityFor(key, 8, 8, 8, -1, 0, 0));
        eq("priorityFor zero look = distSq", 256.0,
                MeshRequestQueue.priorityFor(key, 8, 8, 8, 0, 0, 0));

        long[] clock = {0L};
        var budget = new FrameBudget(1000, 100, () -> clock[0]);
        check("unstarted hasRoom", budget.hasRoom());
        eq("unstarted elapsed 0", 0L, budget.elapsedNanos());
        budget.beginFrame();
        check("room at frame start", budget.hasRoom());
        budget.spendBytes(100);
        check("byte budget exhausted", !budget.hasRoom());
        budget.beginFrame();
        clock[0] += 1000;
        check("time budget exhausted", !budget.hasRoom());
        budget.beginFrame();
        check("beginFrame resets", budget.hasRoom() && budget.bytesUsed() == 0);
        throws_("spend negative", IllegalArgumentException.class, () -> budget.spendBytes(-1));
        throws_("negative budget", IllegalArgumentException.class,
                () -> new FrameBudget(-1, 0, () -> 0L));
        var zero = new FrameBudget(0, 0, () -> clock[0]);
        zero.beginFrame();
        check("zero budget: first unit allowed (anti-starve)", zero.hasRoom());
        zero.spendBytes(1);
        check("zero budget: then closed", !zero.hasRoom());
    }

    static void taskflow() {
        group("taskflow");
        var buckets = new BucketTaskPriorityQueue(3);
        throws_("priorityCount 0", IllegalArgumentException.class,
                () -> new BucketTaskPriorityQueue(0));
        Task low = new SimpleTask(() -> { });
        Task urgent = new SimpleTask(() -> { });
        Task alsoUrgent = new SimpleTask(() -> { });
        check("requeue new = true", buckets.requeue(low, 2));
        buckets.requeue(urgent, 0);
        buckets.requeue(alsoUrgent, 0);
        check("dequeue urgent FIFO first", buckets.dequeue() == urgent);
        check("reprioritize queued = false", !buckets.requeue(low, 0));
        eq("size includes stale entry", 3, buckets.size());
        check("moved task dequeued at new priority", buckets.dequeue() == alsoUrgent);
        check("then moved task", buckets.dequeue() == low);
        check("stale entry skipped, empty null", buckets.dequeue() == null);
        eq("size drained", 0, buckets.size());
        throws_("priority out of range", IllegalArgumentException.class,
                () -> buckets.requeue(new SimpleTask(() -> { }), 3));

        // OneTaskAtATimeExecutor with direct backing: serial, in order,
        // a throwing command does not stop later commands.
        List<Integer> ran = new ArrayList<>();
        var serial = new OneTaskAtATimeExecutor(new ConcurrentLinkedQueue<>(), Runnable::run);
        serial.execute(() -> ran.add(1));
        serial.execute(() -> { throw new RuntimeException("cmd"); }); // prints stack trace
        serial.execute(() -> ran.add(2));
        eq("serial order, exception isolated", List.of(1, 2), ran);
        var rejecting = new OneTaskAtATimeExecutor(new ConcurrentLinkedQueue<>(),
                r -> { throw new RejectedExecutionException("full"); });
        rejecting.execute(() -> ran.add(3));
        eq("rejected backing drains inline", List.of(1, 2, 3), ran);

        AtomicInteger created = new AtomicInteger(), inited = new AtomicInteger(),
                releasedCount = new AtomicInteger();
        var pool = new SimpleObjectPool<Object>(
                p -> { created.incrementAndGet(); return new Object(); },
                o -> inited.incrementAndGet(),
                o -> releasedCount.incrementAndGet(), 1);
        Object o1 = pool.alloc();
        pool.release(o1);
        check("pool reuses released instance", pool.alloc() == o1);
        eq("created once", 1, created.get());
        eq("initializer runs every alloc", 2, inited.get());
        Object o2 = pool.alloc();                 // cache empty now
        pool.release(o1);                          // cached (size 1)
        pool.release(o2);                          // over bound: dropped, postRelease still ran
        eq("postRelease runs even when dropped", 3, releasedCount.get());
        check("next alloc is the cached one", pool.alloc() == o1);
    }
}
