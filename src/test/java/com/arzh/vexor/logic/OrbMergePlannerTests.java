package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Pure-Java harness, same style as LogicPart9Tests. Run with java -ea. */
public final class OrbMergePlannerTests {
    static int checks;

    static void ok(boolean c, String m) {
        checks++;
        if (!c) throw new AssertionError(m);
    }

    static OrbMergePlanner.OrbState orb(long id, double x, int value, int count, int age) {
        return new OrbMergePlanner.OrbState(id, x, 0, 0, value, count, age);
    }

    public static void main(String[] args) {
        OrbMergePlanner planner = new OrbMergePlanner(1.5, 100, 10, 64);

        // value*count is the total: 3*7 + 5*2 = 31, conserved exactly.
        var plan = planner.plan(List.of(orb(1, 0, 3, 7, 20), orb(2, 0.5, 5, 2, 30)));
        ok(plan.xpBefore() == 31 && plan.xpAfter() == 31, "value*count conserved");
        ok(plan.transfers().size() == 1, "one transfer");
        var t = plan.transfers().get(0);
        // Host must be the younger orb (id 1, age 20), donor id 2 emptied.
        ok(t.hostId() == 1 && t.donorId() == 2 && t.movedXp() == 10
                && t.hostTotalAfter() == 31 && t.donorTotalAfter() == 0,
                "younger host receives all, donor removed");
        ok(plan.donorsRemoved() == 1, "donor counted removed");

        // Cap: partial transfer, remainder stays on donor, nothing spawned/lost.
        plan = planner.plan(List.of(orb(1, 0, 90, 1, 20), orb(2, 0.5, 50, 1, 20)));
        ok(plan.xpBefore() == 140 && plan.xpAfter() == 140, "cap case conserved");
        ok(plan.transfers().size() == 1
                && plan.transfers().get(0).hostTotalAfter() == 100
                && plan.transfers().get(0).donorTotalAfter() == 40,
                "partial transfer leaves exact remainder");

        // Already over cap: never a host, never split, total untouched.
        plan = planner.plan(List.of(orb(1, 0, 500, 1, 20), orb(2, 0.5, 5, 1, 20)));
        ok(plan.xpAfter() == 505, "over-cap orb untouched total");
        ok(plan.transfers().stream().noneMatch(tr -> tr.hostId() == 1),
                "over-cap orb is not a host");

        // Huge value*count: long arithmetic, no int overflow, no throw.
        plan = planner.plan(List.of(
                orb(1, 0, Integer.MAX_VALUE, 3, 20), orb(2, 0.5, 7, 1, 20)));
        ok(plan.xpBefore() == 3L * Integer.MAX_VALUE + 7, "long total exact");
        ok(plan.xpAfter() == plan.xpBefore(), "huge total conserved");

        // Young orbs do not donate; far orbs do not merge.
        plan = planner.plan(List.of(orb(1, 0, 10, 1, 20), orb(2, 0.5, 10, 1, 5)));
        ok(plan.transfers().isEmpty() && plan.refusalsTooYoung() == 1,
                "young donor refused");
        plan = planner.plan(List.of(orb(1, 0, 10, 1, 20), orb(2, 50, 10, 1, 20)));
        ok(plan.transfers().isEmpty() && plan.xpAfter() == 20, "far orbs untouched");

        // Older host refused (despawn deadline must not move earlier):
        // id1 age 100, id2 age 20 -> id2 hosts, id1 donates.
        plan = planner.plan(List.of(orb(1, 0, 10, 1, 100), orb(2, 0.5, 10, 1, 20)));
        ok(plan.transfers().size() == 1 && plan.transfers().get(0).hostId() == 2,
                "younger orb hosts older donor");

        // Empty / single: no transfers, conserved.
        ok(planner.plan(List.of()).xpAfter() == 0, "empty plan");
        ok(planner.plan(List.of(orb(1, 0, 9, 9, 99))).transfers().isEmpty(),
                "single orb untouched");

        // Transfer bound per plan is honoured.
        OrbMergePlanner bounded = new OrbMergePlanner(1.5, 100000, 10, 3);
        List<OrbMergePlanner.OrbState> many = new ArrayList<>();
        for (int i = 0; i < 50; i++) many.add(orb(i, i * 0.1, 10, 1, 50));
        ok(bounded.plan(many).transfers().size() <= 3, "transfer bound honoured");

        // Flood: conservation + cap + determinism under random input.
        Random rnd = new Random(42);
        List<OrbMergePlanner.OrbState> flood = new ArrayList<>();
        long floodTotal = 0;
        for (int i = 0; i < 2000; i++) {
            var o = new OrbMergePlanner.OrbState(i, rnd.nextDouble() * 20, 0,
                    rnd.nextDouble() * 20, 1 + rnd.nextInt(50), 1 + rnd.nextInt(4),
                    10 + rnd.nextInt(500));
            flood.add(o);
            floodTotal += o.totalXp();
        }
        OrbMergePlanner big = new OrbMergePlanner(1.5, 1024, 10, 100000);
        var floodPlan = big.plan(flood);
        ok(floodPlan.xpBefore() == floodTotal && floodPlan.xpAfter() == floodTotal,
                "flood conserved");
        ok(floodPlan.transfers().stream()
                        .allMatch(tr -> tr.hostTotalAfter() <= 1024),
                "flood cap respected");
        ok(big.plan(flood).transfers().equals(floodPlan.transfers()),
                "deterministic plan");

        // Bad snapshots rejected, not silently planned around.
        boolean threw = false;
        try {
            planner.plan(List.of(orb(1, 0, 10, 1, 20), orb(1, 0, 10, 1, 20)));
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        ok(threw, "duplicate id rejected");
        threw = false;
        try {
            new OrbMergePlanner.OrbState(1, Double.NaN, 0, 0, 10, 1, 20);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        ok(threw, "NaN position rejected");

        System.out.println("OrbMergePlannerTests: " + checks + " checks passed");
    }
}
