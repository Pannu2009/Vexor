package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.Aggressiveness;
import com.arzh.vexor.chroniccore.BackgroundGate;
import com.arzh.vexor.chroniccore.MemoryTrimmer;
import com.arzh.vexor.chroniccore.MetricsSnapshot;
import com.arzh.vexor.chroniccore.PressureListener;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lane #4: dead-memory hygiene in ChronicBrain/ActionLadder.
 * Registration is identity-de-duplicated and capped, lanes/listeners
 * can unregister (restoring their budget when actively cut, calling
 * nothing in observe-only), and unload/stop drop the stale snapshot
 * and behavior decision. No System.gc, no chunk unload.
 */
class DeadMemoryCleanupTest {

    private static MetricsSnapshot snap(long used, long max) {
        return MetricsSnapshot.builder(0).heap(used, max)
                .oldGen(used, max).build();
    }

    private static BrainConfig active() {
        return new BrainConfig(true, Aggressiveness.BALANCED, 0, false,
                250, 0, 60_000);
    }

    static final class FakeTrimmer implements MemoryTrimmer {
        final List<Double> trims = new ArrayList<>();
        int clears;
        public void trimToFraction(double f) { trims.add(f); }
        public void clearSoftCaches() { clears++; }
    }

    static final class FakeBackground implements BackgroundGate {
        final List<Double> budgets = new ArrayList<>();
        public void setBackgroundBudgetFraction(double f) {
            budgets.add(f);
        }
    }

    @Test
    void duplicateRegistrationDispatchesOnce() {
        FakeTrimmer trimmer = new FakeTrimmer();
        FakeBackground gate = new FakeBackground();
        AtomicInteger notified = new AtomicInteger();
        PressureListener listener =
                (from, to, snapshot, score) -> notified.incrementAndGet();
        ChronicBrain brain = ChronicBrain.builder(active(),
                        now -> snap(100, 100))
                .trimmer(trimmer).trimmer(trimmer)
                .backgroundGate(gate).backgroundGate(gate)
                .listener(listener).listener(listener)
                .build();
        // Live re-registration of the same instances (host re-wiring
        // on every level load) must not stack duplicates either.
        assertTrue(brain.registerTrimmer(trimmer));
        assertTrue(brain.registerBackgroundGate(gate));
        assertTrue(brain.registerListener(listener));
        assertEquals(1, brain.listenerCount());

        brain.start();
        brain.tick(0); // EMERGENCY: clear soft, background 0
        assertEquals(1, trimmer.clears);
        assertEquals(List.of(0.0), gate.budgets);
        assertEquals(1, notified.get());
        brain.stop();
    }

    @Test
    void unregisterRestoresAndReleasesLane() {
        FakeTrimmer trimmer = new FakeTrimmer();
        FakeBackground gate = new FakeBackground();
        AtomicInteger notified = new AtomicInteger();
        PressureListener listener =
                (from, to, snapshot, score) -> notified.incrementAndGet();
        AtomicLong heap = new AtomicLong(100);
        ChronicBrain brain = ChronicBrain.builder(active(),
                        now -> snap(heap.get(), 100))
                .trimmer(trimmer).backgroundGate(gate)
                .listener(listener).build();
        brain.start();
        brain.tick(0); // EMERGENCY, budgets cut
        assertEquals(List.of(0.0), gate.budgets);
        assertEquals(1, notified.get());

        // Detach while cut: budget restored, then released.
        assertTrue(brain.unregisterBackgroundGate(gate));
        assertEquals(List.of(0.0, 1.0), gate.budgets);
        assertFalse(brain.unregisterBackgroundGate(gate));
        assertTrue(brain.unregisterTrimmer(trimmer));
        assertTrue(trimmer.trims.contains(1.0),
                "trimmer restored on unregister: " + trimmer.trims);
        assertTrue(brain.unregisterListener(listener));
        assertEquals(0, brain.listenerCount());

        heap.set(0);
        brain.tick(250); // step down: removed lanes hear nothing more
        assertEquals(List.of(0.0, 1.0), gate.budgets);
        assertEquals(1, notified.get());
        brain.stop();
    }

    @Test
    void observeOnlyUnregisterCallsNothing() {
        FakeBackground gate = new FakeBackground();
        ChronicBrain brain = ChronicBrain.builder(
                        BrainConfig.defaults(), now -> snap(100, 100))
                .backgroundGate(gate).build();
        assertTrue(brain.config().observeOnly());
        brain.start();
        brain.tick(0);
        assertTrue(gate.budgets.isEmpty(), "observe-only dispatch");
        assertTrue(brain.unregisterBackgroundGate(gate));
        assertTrue(gate.budgets.isEmpty(),
                "observe-only unregister must not restore-call");
        brain.stop();
    }

    @Test
    void listenerAndLaneCapsBoundGrowth() {
        AtomicInteger notified = new AtomicInteger();
        List<FakeBackground> gates = new ArrayList<>();
        ChronicBrain brain = ChronicBrain.builder(active(),
                now -> snap(100, 100)).build();
        for (int i = 0; i < ChronicBrain.MAX_LISTENERS + 16; i++) {
            brain.registerListener(
                    (from, to, snapshot, score) -> notified.incrementAndGet());
        }
        for (int i = 0; i < ActionLadder.MAX_LANES_PER_KIND + 16; i++) {
            FakeBackground gate = new FakeBackground();
            gates.add(gate);
            brain.registerBackgroundGate(gate);
        }
        assertEquals(ChronicBrain.MAX_LISTENERS, brain.listenerCount());

        brain.start();
        brain.tick(0); // EMERGENCY transition + background cut
        assertEquals(ChronicBrain.MAX_LISTENERS, notified.get());
        long dispatched = gates.stream()
                .filter(g -> !g.budgets.isEmpty()).count();
        assertEquals(ActionLadder.MAX_LANES_PER_KIND, dispatched);
        brain.stop();
    }

    @Test
    void unloadAndStopClearStaleSnapshotAndBehavior() {
        ChronicBrain brain = ChronicBrain.builder(active(),
                now -> snap(10, 100)).build();
        brain.start();
        brain.tick(0);
        assertTrue(brain.lastSnapshot().isPresent());
        assertTrue(brain.lastBehavior().isPresent());

        brain.onLevelUnload();
        assertTrue(brain.lastSnapshot().isEmpty(),
                "stale snapshot retained after unload");
        assertTrue(brain.lastBehavior().isEmpty(),
                "stale behavior retained after unload");

        brain.tick(250);
        assertTrue(brain.lastSnapshot().isPresent());
        brain.stop();
        assertTrue(brain.lastSnapshot().isEmpty());
        assertTrue(brain.lastBehavior().isEmpty());
    }
}
