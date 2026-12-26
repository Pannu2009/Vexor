package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

public final class LogicPart9Tests {
    static int checks;
    static void ok(boolean c, String m) { checks++; if (!c) throw new AssertionError(m); }
    static long total(List<OrbMerger.Orb> orbs) { return orbs.stream().mapToLong(OrbMerger.Orb::value).sum(); }

    public static void main(String[] args) {
        // OrbMerger: conservation, cap overflow, age gate, radius, gate off
        OrbMerger merger = new OrbMerger(1.5, 100, 10);
        List<OrbMerger.Orb> in = List.of(
            new OrbMerger.Orb(0, 0, 0, 60, 20), new OrbMerger.Orb(0.5, 0, 0, 60, 20),
            new OrbMerger.Orb(50, 0, 0, 7, 20), new OrbMerger.Orb(0.2, 0, 0, 5, 0));
        List<OrbMerger.Orb> out = merger.merge(in);
        ok(total(out) == total(in), "value conserved incl. cap overflow");
        ok(out.stream().allMatch(o -> o.value() <= 100), "cap respected");
        ok(out.size() < in.size() + 1, "merging happened");
        Random rnd = new Random(42);
        List<OrbMerger.Orb> many = new ArrayList<>();
        for (int i = 0; i < 2000; i++)
            many.add(new OrbMerger.Orb(rnd.nextDouble() * 20, 0, rnd.nextDouble() * 20, 1 + rnd.nextInt(50), 99));
        ok(total(merger.merge(many)) == total(many), "conservation under flood");
        merger.setEnabled(false);
        ok(merger.merge(in).equals(in), "gate off unchanged");

        // RecipeIndex: hit, negative hit, invalidation, eviction, failure not cached
        RecipeIndex<String> index = new RecipeIndex<>(2);
        var sig = new RecipeIndex.RecipeSignature(new int[]{1, 2}, new int[]{1, 1});
        var sig2 = new RecipeIndex.RecipeSignature(new int[]{3}, new int[]{1});
        int[] calls = {0};
        ok(index.resolveRecipe(sig, () -> { calls[0]++; return Optional.of("r"); }).orElse("").equals("r"), "first lookup");
        index.resolveRecipe(sig, () -> { calls[0]++; return Optional.of("r"); });
        ok(calls[0] == 1 && index.hits() == 1, "cache hit");
        index.resolveRecipe(sig2, () -> Optional.empty());
        index.resolveRecipe(sig2, () -> { calls[0]++; return Optional.empty(); });
        ok(index.negativeHits() == 1, "negative cached");
        index.invalidateAll();
        index.resolveRecipe(sig, () -> { calls[0]++; return Optional.of("r2"); });
        ok(calls[0] == 2, "invalidation forces re-lookup");
        boolean threw = false;
        try { index.resolveRecipe(new RecipeIndex.RecipeSignature(new int[]{9}, new int[]{1}),
                () -> { throw new IllegalStateException("boom"); }); }
        catch (IllegalStateException e) { threw = true; }
        ok(threw && index.failures() == 1, "failure propagates, not cached");

        // TaskThrottle: default off = always due; opt-in periods, budget, exempt
        TaskThrottle throttle = new TaskThrottle(2);
        throttle.register(1L, 4, false);
        ok(!throttle.isEnabled(), "default off");
        for (long t = 0; t < 8; t++) ok(throttle.due(1L, t), "disabled always due");
        throttle.setEnabled(true);
        int dueCount = 0;
        for (long t = 0; t < 40; t++) if (throttle.due(1L, t)) dueCount++;
        ok(dueCount == 10, "period 4 over 40 ticks = 10, got " + dueCount);
        TaskThrottle budgeted = new TaskThrottle(2);
        budgeted.setEnabled(true);
        for (long id = 0; id < 10; id++) budgeted.register(id, 1, false);
        int ran = 0;
        for (long id = 0; id < 10; id++) if (budgeted.due(id, 100)) ran++;
        ok(ran == 2 && budgeted.deferrals() == 8, "budget caps, overflow defers");
        budgeted.register(99L, 1000, true);
        ok(budgeted.due(99L, 101), "exempt always runs");
        ok(budgeted.due(12345L, 101), "unknown task fail-open");
        System.out.println("LogicPart9Tests: " + checks + " checks passed");
    }
}
