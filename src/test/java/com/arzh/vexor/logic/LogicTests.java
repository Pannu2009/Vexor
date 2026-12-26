package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** Plain-Java harness, no framework. Run: java com.arzh.vexor.logic.LogicTests */
public final class LogicTests {
    private static int checks;
    private static void check(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        gridEqualsBruteForce();
        schedulerFairnessAndBudget();
        broadphaseEqualsBruteForce();
        poolAndRing();
        tickGateDefaultOff();
        System.out.println("LogicTests: all " + checks + " checks passed");
    }

    private static void gridEqualsBruteForce() {
        Random rnd = new Random(12345L);
        EntityGrid grid = new EntityGrid();
        record P(double x, double y, double z) {}
        java.util.Map<Long, P> truth = new java.util.HashMap<>();
        for (long id = 0; id < 2000; id++) {
            P p = new P(rnd.nextDouble() * 400 - 200, rnd.nextDouble() * 128 - 64,
                        rnd.nextDouble() * 400 - 200);
            truth.put(id, p);
            grid.put(id, p.x(), p.y(), p.z());
        }
        // moves and removals
        for (long id = 0; id < 2000; id += 7) {
            P p = new P(rnd.nextDouble() * 400 - 200, 0, rnd.nextDouble() * 400 - 200);
            truth.put(id, p);
            grid.put(id, p.x(), p.y(), p.z());
        }
        for (long id = 0; id < 2000; id += 11) {
            truth.remove(id);
            check(grid.remove(id), "remove existing");
        }
        check(!grid.remove(999999L), "remove missing false");
        for (int trial = 0; trial < 200; trial++) {
            double cx = rnd.nextDouble() * 400 - 200, cz = rnd.nextDouble() * 400 - 200;
            double r = rnd.nextDouble() * 60;
            Set<Long> expected = new HashSet<>();
            for (var e : truth.entrySet()) {
                double dx = e.getValue().x() - cx, dy = e.getValue().y(), dz = e.getValue().z() - cz;
                if (dx * dx + dy * dy + dz * dz <= r * r) expected.add(e.getKey());
            }
            Set<Long> actual = new HashSet<>(grid.queryRadius(cx, 0, cz, r));
            check(expected.equals(actual), "radius query equals brute force trial " + trial);
        }
        // gate off = brute force path, same answer
        grid.gate().setEnabled(false);
        Set<Long> off = new HashSet<>(grid.queryBox(-50, -100, -50, 50, 100, 50));
        Set<Long> expectedBox = new HashSet<>();
        for (var e : truth.entrySet()) {
            P p = e.getValue();
            if (p.x() >= -50 && p.x() <= 50 && p.y() >= -100 && p.y() <= 100
                    && p.z() >= -50 && p.z() <= 50) expectedBox.add(e.getKey());
        }
        check(off.equals(expectedBox), "gate-off box query equals brute force");
    }

    private static void schedulerFairnessAndBudget() {
        GoalScheduler sched = new GoalScheduler();
        AtomicInteger[] counts = {new AtomicInteger(), new AtomicInteger(), new AtomicInteger()};
        int[] weights = {1, 2, 3};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            sched.register(new GoalScheduler.Task() {
                public int cost() { return 1; }
                public void run() { counts[idx].incrementAndGet(); }
            }, weights[i], false);
        }
        for (int tick = 0; tick < 600; tick++) {
            long spent = sched.tick(6);
            check(spent <= 6, "budget respected");
        }
        // DRR shares proportional to weights 1:2:3, within a small tolerance
        double total = counts[0].get() + counts[1].get() + counts[2].get();
        check(Math.abs(counts[0].get() / total - 1.0 / 6) < 0.03, "share w1 " + counts[0].get());
        check(Math.abs(counts[1].get() / total - 2.0 / 6) < 0.03, "share w2 " + counts[1].get());
        check(Math.abs(counts[2].get() / total - 3.0 / 6) < 0.03, "share w3 " + counts[2].get());
        check(counts[0].get() > 0, "no starvation");

        // unbounded default: everything runs every tick
        GoalScheduler open = new GoalScheduler();
        AtomicInteger runs = new AtomicInteger();
        open.register(new GoalScheduler.Task() {
            public int cost() { return 1000; }
            public void run() { runs.incrementAndGet(); }
        }, 1, false);
        open.tick(Long.MAX_VALUE);
        check(runs.get() == 1, "unbounded runs all");

        // urgent bypasses finite budget; failing task fail-open
        GoalScheduler s2 = new GoalScheduler();
        AtomicInteger urgentRuns = new AtomicInteger();
        s2.register(new GoalScheduler.Task() {
            public int cost() { return 5; }
            public void run() { urgentRuns.incrementAndGet(); }
        }, 1, true);
        s2.register(new GoalScheduler.Task() {
            public int cost() { return 1; }
            public void run() { throw new RuntimeException("boom"); }
        }, 1, false);
        s2.tick(1);
        check(urgentRuns.get() == 1, "urgent bypasses budget");
        check(s2.gate().counters().snapshot().errors() >= 1, "failure counted, not thrown");
    }

    private static void broadphaseEqualsBruteForce() {
        Random rnd = new Random(777L);
        for (int trial = 0; trial < 100; trial++) {
            List<CollisionBroadphase.Aabb> boxes = new ArrayList<>();
            for (int i = 0; i < 120; i++) {
                double x = rnd.nextDouble() * 100 - 50, y = rnd.nextDouble() * 40, z = rnd.nextDouble() * 100 - 50;
                double sx = rnd.nextDouble() * 4, sy = rnd.nextDouble() * 4, sz = rnd.nextDouble() * 4;
                boxes.add(new CollisionBroadphase.Aabb(x, y, z, x + sx, y + sy, z + sz));
            }
            // degenerate + touching boxes
            boxes.add(new CollisionBroadphase.Aabb(0, 0, 0, 0, 0, 0));
            boxes.add(new CollisionBroadphase.Aabb(0, 0, 0, 1, 1, 1));
            boxes.add(new CollisionBroadphase.Aabb(1, 0, 0, 2, 1, 1));
            Set<String> expected = new HashSet<>();
            for (int i = 0; i < boxes.size(); i++)
                for (int j = i + 1; j < boxes.size(); j++) {
                    var a = boxes.get(i); var b = boxes.get(j);
                    if (a.minX() <= b.maxX() && b.minX() <= a.maxX()
                            && a.minY() <= b.maxY() && b.minY() <= a.maxY()
                            && a.minZ() <= b.maxZ() && b.minZ() <= a.maxZ()) {
                        expected.add(i + ":" + j);
                    }
                }
            Set<String> actual = new HashSet<>();
            for (var p : new CollisionBroadphase().overlappingPairs(boxes)) {
                actual.add(p.first() + ":" + p.second());
            }
            check(expected.equals(actual), "broadphase equals brute force trial " + trial);
        }
    }

    private static void poolAndRing() {
        AtomicInteger resets = new AtomicInteger();
        ObjectPool<StringBuilder> pool = new ObjectPool<>(StringBuilder::new,
                sb -> { sb.setLength(0); resets.incrementAndGet(); }, 4);
        StringBuilder a = pool.borrow();
        a.append("x");
        pool.release(a);
        check(resets.get() == 1, "reset exactly once");
        StringBuilder b = pool.borrow();
        check(b == a, "pool reuses identity");
        check(b.length() == 0, "reset applied");
        pool.release(b);
        boolean threw = false;
        try { pool.release(b); } catch (IllegalStateException e) { threw = true; }
        check(threw, "double release rejected");
        check(pool.reusedCount() >= 1, "reuse counted");

        RingQueue<Integer> ring = new RingQueue<>(4, RingQueue.Overflow.OVERWRITE_OLDEST);
        for (int i = 1; i <= 6; i++) check(ring.offer(i), "overwrite offer");
        check(ring.size() == 4, "ring bounded");
        check(ring.poll() == 3 && ring.poll() == 4 && ring.poll() == 5 && ring.poll() == 6,
                "ring order after overwrite");
        check(ring.poll() == null, "empty poll null");
        RingQueue<Integer> rejecting = new RingQueue<>(2, RingQueue.Overflow.REJECT_NEW);
        check(rejecting.offer(1) && rejecting.offer(2) && !rejecting.offer(3), "reject when full");
        boolean badCap = false;
        try { new RingQueue<>(3, RingQueue.Overflow.REJECT_NEW); }
        catch (IllegalArgumentException e) { badCap = true; }
        check(badCap, "non-power-of-two rejected");
    }

    private static void tickGateDefaultOff() {
        TickDistanceGate gate = new TickDistanceGate(32, 20);
        check(!gate.isEnabled(), "default OFF");
        check(gate.shouldTick(1_000_000, 0), "disabled always ticks (vanilla)");
        gate.setEnabled(true);
        check(gate.shouldTick(100, 0), "near ticks");
        check(!gate.shouldTick(100_000, 0), "far skips when enabled");
        check(gate.shouldTick(100_000, 20), "max skip interval guarantees tick");
        var snap = gate.gate().counters().snapshot();
        check(snap.skipped() == 1 && snap.allowed() >= 3, "counters record allowed/skipped");
    }
}
