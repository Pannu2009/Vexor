package com.arzh.vexor.client.render.bake;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Plain main-method tests for bake orchestration. Run: java BakeTest */
public final class BakeTest {

    private static int failures;

    private static void check(boolean condition, String name) {
        System.out.println((condition ? "PASS " : "FAIL ") + name);
        if (!condition) {
            failures++;
        }
    }

    private static SectionSnapshot snapshot(SectionRef ref) {
        return new SectionSnapshot() {
            @Override public SectionRef section() { return ref; }
            @Override public int blockStateId(int x, int y, int z) { return 0; }
            @Override public boolean cancellationRequested() { return false; }
        };
    }

    public static void main(String[] args) throws Exception {
        boundedQueueRejectsAndCoalesces();
        cancellationPreventsMeshedDelivery();
        neighbourSignalExpansion();
        failingMesherFailsOpenAndPoolSurvives();
        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILURES");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static void boundedQueueRejectsAndCoalesces() {
        BakeQueue queue = new BakeQueue(2);
        SectionRef a = new SectionRef(0, 0, 0);
        SectionRef b = new SectionRef(1, 0, 0);
        SectionRef c = new SectionRef(2, 0, 0);
        Optional<BakeTicket> first = queue.submit(a, 10, () -> snapshot(a), o -> { });
        queue.submit(b, 5, () -> snapshot(b), o -> { });
        Optional<BakeTicket> rejected = queue.submit(c, 1, () -> snapshot(c), o -> { });
        check(rejected.isEmpty(), "full queue rejects new section");
        Optional<BakeTicket> again = queue.submit(a, 1, () -> snapshot(a), o -> { });
        check(again.isPresent() && again.get() == first.get(),
                "duplicate submit coalesces to same ticket");
        check(queue.size() == 2, "coalescing does not grow queue");
    }

    private static void cancellationPreventsMeshedDelivery() throws Exception {
        CountDownLatch mesherEntered = new CountDownLatch(1);
        CountDownLatch releaseMesher = new CountDownLatch(1);
        AtomicInteger meshCalls = new AtomicInteger();
        SectionMesher blocking = snap -> {
            meshCalls.incrementAndGet();
            mesherEntered.countDown();
            releaseMesher.await(5, TimeUnit.SECONDS);
            return MeshPayload.empty();
        };
        ConcurrentLinkedQueue<BakeOutcome> outcomes = new ConcurrentLinkedQueue<>();
        try (BakeCrew crew = new BakeCrew(new BakeQueue(16), blocking, 1)) {
            crew.start();
            SectionRef first = new SectionRef(0, 0, 0);
            SectionRef second = new SectionRef(5, 0, 0);
            crew.submit(first, 0, () -> snapshot(first), outcomes::add);
            check(mesherEntered.await(5, TimeUnit.SECONDS), "worker picked first job");
            BakeTicket queued = crew.submit(second, 1, () -> snapshot(second), outcomes::add)
                    .orElseThrow();
            check(queued.cancel(), "queued ticket cancels");
            releaseMesher.countDown();
            Thread.sleep(300);
            boolean secondMeshed = outcomes.stream().anyMatch(
                    o -> o instanceof BakeOutcome.Meshed m && m.section().equals(second));
            boolean secondCancelled = outcomes.stream().anyMatch(
                    o -> o instanceof BakeOutcome.Cancelled x && x.section().equals(second));
            check(!secondMeshed, "cancelled section never delivered as meshed");
            check(secondCancelled, "cancelled section delivered as Cancelled");
            check(meshCalls.get() == 1, "mesher never ran for cancelled section");
        }
    }

    private static void neighbourSignalExpansion() {
        check(NeighborSignal.affectedSections(8, 8, 8).size() == 1,
                "interior block affects 1 section");
        check(NeighborSignal.affectedSections(0, 8, 8).size() == 2,
                "face-border block affects 2 sections");
        check(NeighborSignal.affectedSections(0, 0, 8).size() == 4,
                "edge block affects 4 sections");
        List<SectionRef> corner = NeighborSignal.affectedSections(0, 0, 0);
        check(corner.size() == 8, "corner block affects 8 sections");
        check(corner.contains(new SectionRef(-1, -1, -1)),
                "corner expansion includes diagonal neighbour");
        check(NeighborSignal.affectedSections(15, 15, 15)
                        .contains(new SectionRef(1, 1, 1)),
                "max-border expansion goes positive");
        // Signal enqueues through a crew queue (not started: inspect queue).
        BakeCrew crew = new BakeCrew(new BakeQueue(64),
                snap -> MeshPayload.empty(), 1);
        List<BakeTicket> tickets = NeighborSignal.signal(crew, 0, 8, 8,
                new SectionRef(0, 0, 0), BakeTest::snapshot, o -> { });
        check(tickets.size() == 2 && crew.queue().size() == 2,
                "signal enqueues affected sections");
        crew.close();
    }

    private static void failingMesherFailsOpenAndPoolSurvives() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        SectionMesher flaky = snap -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("boom");
            }
            return new MeshPayload(new byte[]{1, 2, 3}, 1);
        };
        ConcurrentLinkedQueue<BakeOutcome> outcomes = new ConcurrentLinkedQueue<>();
        CountDownLatch both = new CountDownLatch(2);
        try (BakeCrew crew = new BakeCrew(new BakeQueue(16), flaky, 1)) {
            crew.start();
            SectionRef bad = new SectionRef(0, 0, 0);
            SectionRef good = new SectionRef(1, 0, 0);
            crew.submit(bad, 0, () -> snapshot(bad), o -> { outcomes.add(o); both.countDown(); });
            crew.submit(good, 1, () -> snapshot(good), o -> { outcomes.add(o); both.countDown(); });
            check(both.await(5, TimeUnit.SECONDS), "both outcomes delivered");
            check(outcomes.stream().anyMatch(o -> o instanceof BakeOutcome.VanillaFallback),
                    "failing mesher yields fail-open outcome");
            check(outcomes.stream().anyMatch(o -> o instanceof BakeOutcome.Meshed),
                    "pool survives and meshes next section");
            check(crew.failedCount() == 1 && crew.meshedCount() == 1,
                    "crew counters track failure and success");
        }
    }
}
