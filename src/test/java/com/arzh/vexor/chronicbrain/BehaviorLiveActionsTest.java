package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccache.CacheRegistry;
import com.arzh.vexor.chroniccache.Trimable;
import com.arzh.vexor.chroniccache.CacheMetrics;
import com.arzh.vexor.chroniccache.WeightedCache;
import com.arzh.vexor.chroniccompact.SectionStore;
import com.arzh.vexor.chroniccore.Aggressiveness;
import com.arzh.vexor.chroniccore.BackgroundGate;
import com.arzh.vexor.chroniccore.ChronicSuiteInit;
import com.arzh.vexor.chroniccore.DistanceCap;
import com.arzh.vexor.chroniccore.MaintenanceTask;
import com.arzh.vexor.chroniccore.MemoryTrimmer;
import com.arzh.vexor.chroniccore.MeshingGate;
import com.arzh.vexor.chroniccore.MetricsSnapshot;
import com.arzh.vexor.chroniccore.PressureState;
import com.arzh.vexor.chronicload.BoundedLoadScheduler;
import com.arzh.vexor.chronicstore.ChronicStore;
import com.arzh.vexor.chronicstore.ResourceKind;
import com.arzh.vexor.chronicstream.ChronicStream;
import com.arzh.vexor.chronicstream.DemandPriority;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lane #3: BehaviorPolicy wired to real safe actions. RAM trim, CPU
 * background defer, chunk-queue prioritise, idle maintenance and
 * stepwise RECOVERY restore, with NORMAL/WATCH/PRESSURE/CRITICAL
 * (+EMERGENCY) hysteresis. No System.gc, no chunk unload, no
 * off-thread host mutation: cross-thread lanes are volatile
 * hand-offs applied by the owning thread.
 */
class BehaviorLiveActionsTest {

    private static MetricsSnapshot snap(long used, long max) {
        return MetricsSnapshot.builder(0).heap(used, max).oldGen(used, max).build();
    }

    private static BrainConfig active(long dwellMs) {
        return new BrainConfig(true, Aggressiveness.BALANCED, 0, false,
                250, dwellMs, 60_000);
    }

    static final class FakeTrimmer implements MemoryTrimmer {
        final List<Double> trims = new ArrayList<>();
        int clears;
        public void trimToFraction(double f) { trims.add(f); }
        public void clearSoftCaches() { clears++; }
    }

    static final class FakeGate implements MeshingGate, DistanceCap, BackgroundGate {
        final List<Double> background = new ArrayList<>();
        final List<Double> extraRender = new ArrayList<>();
        final List<String> chunkOrders = new ArrayList<>();
        int workerCap = MeshingGate.UNCAPPED;
        boolean paused, pausedExceptVisible, capsCleared;
        public int workerCount() { return 4; }
        public void setWorkerCap(int max) { workerCap = max; }
        public void setPaused(boolean p) { paused = p; }
        public void setPausedExceptVisible(boolean p) { pausedExceptVisible = p; }
        public void setChunkOrder(ChunkOrder order, int radius) {
            chunkOrders.add(order + "@" + radius);
        }
        public void capEntityDistance(int steps) { }
        public void capRenderDistance(int steps) { }
        public void clearCaps() { capsCleared = true; }
        public void setExtraRenderBudgetFraction(double f) { extraRender.add(f); }
        public void setBackgroundBudgetFraction(double f) { background.add(f); }
    }

    @Test
    void ramTrimAndCpuDeferDispatchOnChangeOnly() {
        FakeTrimmer trimmer = new FakeTrimmer();
        FakeGate gate = new FakeGate();
        AtomicLong heap = new AtomicLong(100);
        HostSignals cpuHot = new HostSignals() {
            public double cpuRatio() { return 0.90; }
        };
        ChronicBrain brain = ChronicBrain.builder(active(0),
                        now -> snap(heap.get(), 100))
                .trimmer(trimmer).meshingGate(gate).distanceCap(gate)
                .backgroundGate(gate).hostSignals(cpuHot).build();
        brain.start();
        brain.tick(0); // heap 100% -> EMERGENCY, clear soft, bg 0
        assertEquals(PressureState.EMERGENCY, brain.state());
        assertEquals(1, trimmer.clears);
        assertEquals(List.of(0.0), gate.background);
        brain.tick(250); // steady EMERGENCY: no repeated clear/trim
        assertEquals(1, trimmer.clears);
        assertEquals(List.of(0.0), gate.background);
        brain.stop(); // restore all lanes
        assertEquals(1.0, gate.background.get(gate.background.size() - 1), 1e-9);
        assertTrue(trimmer.trims.contains(1.0));
    }

    @Test
    void recoveryRestoresBudgetsStepwiseWithHysteresis() {
        FakeTrimmer trimmer = new FakeTrimmer();
        FakeGate gate = new FakeGate();
        AtomicLong heap = new AtomicLong(90); // CRITICAL territory
        ChronicBrain brain = ChronicBrain.builder(active(0),
                        now -> snap(heap.get(), 100))
                .trimmer(trimmer).backgroundGate(gate).build();
        brain.start();
        brain.tick(0);
        assertTrue(brain.state().ordinal() >= PressureState.CRITICAL.ordinal(),
                "state=" + brain.state());
        assertEquals(List.of(0.0), gate.background);

        heap.set(0); // pressure gone: step down one state per tick (dwell 0)
        List<ChronicBrain.BrainPhase> phases = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            brain.tick(i * 250L);
            phases.add(brain.phase());
        }
        assertEquals(PressureState.NORMAL, brain.state());
        assertTrue(phases.contains(ChronicBrain.BrainPhase.RECOVERY),
                "phases=" + phases);
        assertEquals(ChronicBrain.BrainPhase.NORMAL, brain.phase());
        // Background budget only ever loosened by <= 0.25 per step.
        double prev = 0.0;
        for (double f : gate.background) {
            assertTrue(f - prev <= 0.25 + 1e-9,
                    "restore jump " + prev + " -> " + f);
            prev = f;
        }
        assertEquals(1.0, prev, 1e-9);
        brain.stop();
    }

    @Test
    void chunkQueueOrderAndIdleMaintenance() {
        FakeGate gate = new FakeGate();
        AtomicInteger maintenance = new AtomicInteger();
        MaintenanceTask task = new MaintenanceTask() {
            public String name() { return "fake"; }
            public void runSlice(long budgetMs) { maintenance.incrementAndGet(); }
        };
        // Calm heap, huge meshing queue, long idle: queue lane wins,
        // maintenance must NOT run while a lane is hot.
        MetricsSnapshot backlog = MetricsSnapshot.builder(0)
                .heap(10, 100).oldGen(10, 100).meshingQueueDepth(600).build();
        HostSignals idle = new HostSignals() {
            public long idleMs() { return 60_000; }
        };
        ChronicBrain brain = ChronicBrain.builder(active(0), now -> backlog)
                .meshingGate(gate).maintenanceTask(task)
                .hostSignals(idle).build();
        brain.start();
        brain.tick(0);
        assertTrue(gate.chunkOrders.stream()
                        .anyMatch(o -> o.startsWith("NEAREST_ONLY")),
                "chunkOrders=" + gate.chunkOrders);
        assertEquals(0, maintenance.get());
        brain.stop();

        // Calm + idle, no backlog: maintenance runs, rate-limited.
        ChronicBrain calm = ChronicBrain.builder(active(0),
                        now -> snap(10, 100))
                .maintenanceTask(task).hostSignals(idle).build();
        calm.start();
        calm.tick(0);
        calm.tick(250); // inside rate limit: no second run
        assertEquals(1, maintenance.get());
        calm.tick(31_000);
        assertEquals(2, maintenance.get());
        calm.stop();
    }

    @Test
    void loaderAndStreamBudgetDefer() {
        BoundedLoadScheduler<String, Integer> loader =
                new BoundedLoadScheduler<>(16, 4);
        for (int i = 0; i < 8; i++) {
            int v = i;
            loader.submit("k" + i, () -> v);
        }
        loader.setPumpBudgetFraction(0.0);
        assertEquals(0, loader.pump(8));       // deferred, not dropped
        assertEquals(8, loader.queued());
        assertEquals(0, loader.drain());       // no spin on zero budget
        loader.setPumpBudgetFraction(0.5);
        assertEquals(2, loader.pump(4));       // half of 4
        loader.setPumpBudgetFraction(1.0);
        loader.prioritizeQueued((a, b) -> b.compareTo(a)); // reverse
        assertEquals(6, loader.drain());

        ChronicStream<String, String> stream =
                new ChronicStream<>(16, v -> 10L, v -> { });
        stream.demand("prefetch", DemandPriority.PREFETCH, () -> "p");
        stream.demand("visible", DemandPriority.CRITICAL, () -> "v");
        stream.setPumpBudgetFraction(0.0);
        assertEquals(1, stream.pump(8));       // CRITICAL still served
        assertEquals(1, stream.queued());      // prefetch deferred
        stream.setPumpBudgetFraction(1.0);
        assertEquals(1, stream.pump(8));
    }

    @Test
    void streamTrimAndStoreDrainAreOwnerThreadRequests() {
        ChronicStream<String, String> stream =
                new ChronicStream<>(16, v -> 100L, v -> { });
        stream.demand("a", DemandPriority.NORMAL, () -> "a");
        stream.demand("b", DemandPriority.NORMAL, () -> "b");
        stream.pump(2);
        assertEquals(200, stream.residentBytes());
        stream.requestTrim(0.5);               // sampler-thread safe
        assertEquals(200, stream.residentBytes()); // not applied yet
        stream.pump(1);                        // owner applies
        assertEquals(100, stream.residentBytes());

        ChronicStore store = new ChronicStore();
        var handle = store.intern(ResourceKind.TEXTURE, new byte[] {1, 2, 3});
        store.release(handle);
        store.requestDeletionDrain();          // any thread
        assertTrue(store.deletionDrainRequested());
        assertEquals(1, store.drainDeletions(10)); // owner thread drains
        assertFalse(store.deletionDrainRequested());
    }

    @Test
    void registryTrimIsolatesThrowingCache() {
        CacheRegistry registry = new CacheRegistry();
        WeightedCache<String, byte[]> good =
                new WeightedCache<>("good", 100, 10, (k, v) -> v.length);
        good.put("x", new byte[80]);
        registry.register(new Trimable() {
            public String name() { return "broken"; }
            public void trimToFraction(double f) {
                throw new IllegalStateException("boom");
            }
            public void clearSoftCaches() {
                throw new IllegalStateException("boom");
            }
            public CacheMetrics metrics() {
                return new CacheMetrics(0, 0, 0, 0, 0, 0, 0, 0, 0);
            }
        });
        registry.register(good); // registered AFTER the broken cache
        assertThrows(IllegalStateException.class,
                () -> registry.trimAllToFraction(0.5));
        assertTrue(good.currentWeight() <= 50,
                "later cache still trimmed, weight=" + good.currentWeight());
    }

    @Test
    void sectionStoreTrimCapacityKeepsRows() {
        SectionStore sections = new SectionStore();
        for (int i = 0; i < 200; i++) sections.add(i, 1, 15, 0);
        for (int i = 0; i < 190; i++) sections.swapRemove(0);
        int before = sections.capacity();
        sections.trimCapacity();
        assertTrue(sections.capacity() < before);
        assertEquals(10, sections.size());
    }

    @Test
    void suiteInitRunsBrainActiveWithLiveLanes() throws Exception {
        ChronicSuiteInit.shutdown();
        var root = Files.createTempDirectory("chronic-lane3");
        try {
            ChronicSuiteInit.init(root);
            assertNotNull(ChronicSuiteInit.brain());
            assertFalse(ChronicSuiteInit.brain().config().observeOnly(),
                    "suite brain must dispatch live actions");
            // Background gate reaches loader + stream pump budgets.
            ChronicSuiteInit.loader().submit("x", () -> 1);
            assertEquals(1, ChronicSuiteInit.loader().queued());
            assertNotNull(ChronicSuiteInit.phase());
            // Host lane registration after init.
            FakeGate gate = new FakeGate();
            assertTrue(ChronicSuiteInit.registerMeshingGate(gate));
            assertTrue(ChronicSuiteInit.registerDistanceCap(gate));
        } finally {
            ChronicSuiteInit.shutdown();
        }
        assertNull(ChronicSuiteInit.brain());
    }
}
