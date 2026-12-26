package com.arzh.vexor.tick;

/**
 * Plain-Java test harness (no framework). Run:
 * java -cp <classes> com.arzh.vexor.tick.TickSkipTests
 */
public final class TickSkipTests {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    private static TickCoordinator enabled(int budget) {
        return new TickCoordinator(new SkipSettings(true,
                SkipSettings.DEFAULT_NEAR_RADIUS,
                SkipSettings.DEFAULT_RENDER_SKIP_RADIUS,
                SkipSettings.DEFAULT_HURT_WINDOW_TICKS, budget));
    }

    private static double sq(double blocks) {
        return blocks * blocks;
    }

    public static void main(String[] args) {
        defaultOffSkipsNothing();
        exemptionsNeverSkipped();
        recentlyHurtWindow();
        nearAlwaysRuns();
        bandStaggering();
        budgetCapAndReset();
        exemptDoesNotConsumeBudget();
        renderSkipSeparate();
        failOpenInvalidFacts();
        guardedFailOpenTripsAndSticks();
        settingsValidation();
        countersAddUp();

        System.out.println("TickSkipTests: " + checks + " checks, "
                + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void defaultOffSkipsNothing() {
        TickCoordinator coordinator = new TickCoordinator(SkipSettings.disabledByDefault());
        check(!SkipSettings.disabledByDefault().enabled(), "default is OFF (opt-in)");
        for (long tick = 0; tick < 40; tick++) {
            SkipDecision d = coordinator.decide(
                    EntityFacts.plain(7L, sq(500.0)), tick);
            check(d == SkipDecision.RUN_BOTH,
                    "default-off far entity runs at tick " + tick);
        }
        check(coordinator.counters().skippedTick() == 0, "default-off: no tick skips");
        check(coordinator.counters().skippedRender() == 0, "default-off: no render skips");
    }

    private static void exemptionsNeverSkipped() {
        TickCoordinator coordinator = enabled(1);
        double far = sq(500.0);
        EntityFacts[] exempt = {
                new EntityFacts(1, far, Long.MIN_VALUE, true, false, false, false, false),
                new EntityFacts(2, far, Long.MIN_VALUE, false, true, false, false, false),
                new EntityFacts(3, far, Long.MIN_VALUE, false, false, true, false, false),
                new EntityFacts(4, far, Long.MIN_VALUE, false, false, false, true, false),
                new EntityFacts(5, far, Long.MIN_VALUE, false, false, false, false, true),
        };
        String[] labels = {"player", "boss", "named", "leashed", "in-vehicle"};
        for (int i = 0; i < exempt.length; i++) {
            for (long tick = 0; tick < 16; tick++) {
                check(coordinator.decide(exempt[i], tick) == SkipDecision.RUN_BOTH,
                        labels[i] + " never skipped tick " + tick);
            }
        }
        check(coordinator.counters().exemptRuns() == 5L * 16L,
                "exempt runs counted");
    }

    private static void recentlyHurtWindow() {
        TickCoordinator coordinator = enabled(512);
        long hurtAt = 1000L;
        EntityFacts hurt = new EntityFacts(9, sq(500.0), hurtAt,
                false, false, false, false, false);
        check(coordinator.decide(hurt, hurtAt) == SkipDecision.RUN_BOTH,
                "hurt this tick runs");
        check(coordinator.decide(hurt, hurtAt + 100) == SkipDecision.RUN_BOTH,
                "hurt at window edge still exempt");
        boolean skippedAfterWindow = false;
        for (long tick = hurtAt + 101; tick < hurtAt + 120; tick++) {
            if (!coordinator.decide(hurt, tick).shouldTick()) {
                skippedAfterWindow = true;
            }
        }
        check(skippedAfterWindow, "after hurt window, far entity can skip");
        EntityFacts future = new EntityFacts(10, sq(500.0), 5000L,
                false, false, false, false, false);
        check(coordinator.decide(future, 1000L) == SkipDecision.RUN_BOTH,
                "future hurt tick fails open to run");
    }

    private static void nearAlwaysRuns() {
        TickCoordinator coordinator = enabled(1);
        for (long tick = 0; tick < 16; tick++) {
            check(coordinator.decide(EntityFacts.plain(3, sq(32.0)), tick)
                    == SkipDecision.RUN_BOTH, "at near boundary runs tick " + tick);
            check(coordinator.decide(EntityFacts.plain(4, sq(10.0)), tick)
                    == SkipDecision.RUN_BOTH, "inside near runs tick " + tick);
        }
    }

    private static void bandStaggering() {
        // Period by band, boundaries inclusive to nearer band.
        check(TickCoordinator.periodFor(sq(32.0)) == 1, "32 blocks period 1");
        check(TickCoordinator.periodFor(sq(64.0)) == 2, "64 blocks period 2");
        check(TickCoordinator.periodFor(sq(96.0)) == 4, "96 blocks period 4");
        check(TickCoordinator.periodFor(sq(97.0)) == 8, "97 blocks period 8");

        TickCoordinator coordinator = enabled(10_000);
        // Far entity (period 8) runs exactly once in any 8 consecutive ticks.
        int runs = 0;
        for (long tick = 0; tick < 8; tick++) {
            if (coordinator.decide(EntityFacts.plain(42, sq(200.0)), tick)
                    .shouldTick()) {
                runs++;
            }
        }
        check(runs == 1, "far entity runs 1 of 8 ticks, got " + runs);
        // Different ids spread phases: not all wake on the same tick.
        boolean[] wakeTick = new boolean[8];
        for (long id = 0; id < 64; id++) {
            for (long tick = 0; tick < 8; tick++) {
                if (coordinator.decide(EntityFacts.plain(id, sq(200.0)), tick)
                        .shouldTick()) {
                    wakeTick[(int) tick] = true;
                }
            }
        }
        int distinct = 0;
        for (boolean b : wakeTick) {
            if (b) {
                distinct++;
            }
        }
        check(distinct >= 6, "phases spread across ticks, distinct=" + distinct);
    }

    private static void budgetCapAndReset() {
        TickCoordinator coordinator = enabled(3);
        // Near-band period is 1 just beyond near radius? No: 40 blocks is
        // period 2. Use ids/tick where all are due: find a tick and collect
        // due entities first with a huge-budget coordinator.
        TickCoordinator probe = enabled(100_000);
        long tick = 100L;
        java.util.List<Long> dueIds = new java.util.ArrayList<>();
        for (long id = 0; id < 200 && dueIds.size() < 10; id++) {
            if (probe.decide(EntityFacts.plain(id, sq(40.0)), tick).shouldTick()) {
                dueIds.add(id);
            }
        }
        check(dueIds.size() == 10, "probe found 10 due entities");
        int ran = 0;
        int budgetSkipped = 0;
        for (long id : dueIds) {
            SkipDecision d = coordinator.decide(EntityFacts.plain(id, sq(40.0)), tick);
            if (d.shouldTick()) {
                ran++;
            } else {
                budgetSkipped++;
            }
        }
        check(ran == 3, "budget allows exactly 3, ran=" + ran);
        check(budgetSkipped == 7, "rest budget-skipped=" + budgetSkipped);
        check(coordinator.counters().budgetSkips() == 7, "budget skips counted");
        // Next tick budget resets (some of the same ids may not be due;
        // at least the first due one must run).
        boolean anyRanNextTick = false;
        for (long id : dueIds) {
            if (coordinator.decide(EntityFacts.plain(id, sq(40.0)), tick + 2)
                    .shouldTick()) {
                anyRanNextTick = true;
            }
        }
        check(anyRanNextTick, "budget resets on a later tick");
    }

    private static void exemptDoesNotConsumeBudget() {
        TickCoordinator coordinator = enabled(1);
        long tick = 50L;
        EntityFacts boss = new EntityFacts(1, sq(500.0), Long.MIN_VALUE,
                false, true, false, false, false);
        check(coordinator.decide(boss, tick) == SkipDecision.RUN_BOTH,
                "boss runs with budget 1");
        // A due non-exempt entity still gets the single budget slot.
        TickCoordinator probe = enabled(100_000);
        long dueId = -1;
        for (long id = 0; id < 200; id++) {
            if (probe.decide(EntityFacts.plain(id, sq(40.0)), tick).shouldTick()) {
                dueId = id;
                break;
            }
        }
        check(dueId >= 0, "found due entity");
        check(coordinator.decide(EntityFacts.plain(dueId, sq(40.0)), tick)
                .shouldTick(), "exempt did not consume the budget slot");
    }

    private static void renderSkipSeparate() {
        TickCoordinator coordinator = enabled(10_000);
        // Beyond render radius: render skipped even when tick runs.
        boolean sawSkipRenderWithTick = false;
        boolean sawSkipBoth = false;
        for (long tick = 0; tick < 16; tick++) {
            SkipDecision d = coordinator.decide(
                    EntityFacts.plain(42, sq(200.0)), tick);
            check(!d.shouldRender(), "far entity render skipped tick " + tick);
            if (d == SkipDecision.SKIP_RENDER) {
                sawSkipRenderWithTick = true;
            }
            if (d == SkipDecision.SKIP_BOTH) {
                sawSkipBoth = true;
            }
        }
        check(sawSkipRenderWithTick, "tick can run while render skipped");
        check(sawSkipBoth, "both can skip");
        // Inside render radius but staggered: render still happens.
        for (long tick = 0; tick < 8; tick++) {
            SkipDecision d = coordinator.decide(
                    EntityFacts.plain(42, sq(80.0)), tick);
            check(d.shouldRender(), "80-block entity always renders tick " + tick);
        }
    }

    private static void failOpenInvalidFacts() {
        TickCoordinator coordinator = enabled(512);
        check(coordinator.decide(null, 0) == SkipDecision.RUN_BOTH,
                "null facts run");
        check(coordinator.decide(EntityFacts.plain(1, Double.NaN), 0)
                == SkipDecision.RUN_BOTH, "NaN distance runs");
        check(coordinator.decide(EntityFacts.plain(1, -5.0), 0)
                == SkipDecision.RUN_BOTH, "negative distance runs");
        check(coordinator.counters().failOpens() == 2,
                "invalid facts counted as fail-open (null is gate-path)");
    }

    private static void guardedFailOpenTripsAndSticks() {
        SkipCounters counters = new SkipCounters();
        GuardedSkipDecider guarded = new GuardedSkipDecider(
                (facts, tick) -> {
                    throw new IllegalStateException("boom");
                }, counters);
        check(guarded.decide(EntityFacts.plain(1, sq(500.0)), 0)
                == SkipDecision.RUN_BOTH, "throwing delegate fails open");
        check(guarded.tripped(), "gate tripped after exception");
        check(guarded.decide(EntityFacts.plain(1, sq(500.0)), 1)
                == SkipDecision.RUN_BOTH, "tripped gate keeps running everything");
        check(counters.failOpens() == 2, "fail-opens counted");
        guarded.reset();
        check(!guarded.tripped(), "reset re-arms gate");

        GuardedSkipDecider nullGuard = new GuardedSkipDecider(
                (facts, tick) -> null, new SkipCounters());
        check(nullGuard.decide(EntityFacts.plain(1, 0), 0)
                == SkipDecision.RUN_BOTH, "null decision fails open");
        check(nullGuard.tripped(), "null decision trips gate");
    }

    private static void settingsValidation() {
        check(throwsIae(() -> new SkipSettings(true, 0, 96, 100, 512)),
                "zero near radius rejected");
        check(throwsIae(() -> new SkipSettings(true, 32, 16, 100, 512)),
                "render radius below near rejected");
        check(throwsIae(() -> new SkipSettings(true, 32, 96, -1, 512)),
                "negative hurt window rejected");
        check(throwsIae(() -> new SkipSettings(true, 32, 96, 100, 0)),
                "zero budget rejected (not skip-everything)");
        check(throwsIae(() -> new SkipSettings(true, Double.NaN, 96, 100, 512)),
                "NaN near radius rejected");
    }

    private static boolean throwsIae(Runnable runnable) {
        try {
            runnable.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    private static void countersAddUp() {
        TickCoordinator coordinator = enabled(10_000);
        long calls = 0;
        for (long tick = 0; tick < 20; tick++) {
            for (long id = 0; id < 10; id++) {
                coordinator.decide(EntityFacts.plain(id, sq(20.0 + id * 20.0)), tick);
                calls++;
            }
        }
        SkipCounters c = coordinator.counters();
        check(c.decided() == calls, "decided equals calls");
        check(c.ranBoth() + c.skippedTick() <= c.decided() + c.skippedRender(),
                "counter categories are consistent subsets");
        check(c.skippedTick() > 0, "some tick skips happened when enabled");
    }
}
