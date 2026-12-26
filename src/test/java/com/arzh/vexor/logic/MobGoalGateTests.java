package com.arzh.vexor.logic;

/**
 * Plain-Java harness, no framework, matching the existing logic tests.
 * Run: java com.arzh.vexor.logic.MobGoalGateTests
 */
public final class MobGoalGateTests {
    private static int checks;

    private static void check(boolean cond, String msg) {
        checks++;
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    private static final double NEAR_SQ = 16.0 * 16.0;      // 1 chunk
    private static final double MID_SQ = 64.0 * 64.0;       // 4 chunks
    private static final double FAR_SQ = 160.0 * 160.0;     // 10 chunks

    public static void main(String[] args) {
        defaultOffAlwaysRuns();
        nearAndExemptAlwaysRun();
        farBandHoldsButNeverStarves();
        budgetCapsAndClassifies();
        maxSkipForcesRun();
        invalidFactsFailOpen();
        forgetAndClearBoundState();
        disableAfterEnableRunsVanilla();
        countersAddUp();
        System.out.println("MobGoalGateTests: all " + checks + " checks passed");
    }

    private static MobGoalGate enabledGate() {
        MobGoalGate gate = new MobGoalGate(
                MobGoalSettings.disabledByDefault().withEnabled(true));
        check(gate.isEnabled(), "explicit opt-in enables gate");
        return gate;
    }

    private static void defaultOffAlwaysRuns() {
        MobGoalGate gate = new MobGoalGate(MobGoalSettings.disabledByDefault());
        check(!gate.isEnabled(), "default OFF");
        for (long tick = 0; tick < 100; tick++) {
            check(gate.decide(MobGoalFacts.plain(7L, FAR_SQ), tick)
                    == MobGoalDecision.RUN, "disabled always runs (vanilla)");
        }
        check(gate.counters().heldTotal() == 0, "disabled never holds");
        check(gate.counters().disabledRuns() == 100, "disabled runs counted");
    }

    private static void nearAndExemptAlwaysRun() {
        MobGoalGate gate = enabledGate();
        for (long tick = 0; tick < 50; tick++) {
            check(gate.decide(MobGoalFacts.plain(1L, NEAR_SQ), tick)
                    == MobGoalDecision.RUN, "near always runs");
        }
        check(gate.counters().nearRuns() > 0, "near runs counted");

        // Every exemption flag, one at a time, far away, many ticks.
        boolean[][] flags = new boolean[10][10];
        for (int i = 0; i < 10; i++) {
            flags[i][i] = true;
        }
        for (int i = 0; i < 10; i++) {
            boolean[] f = flags[i];
            MobGoalFacts facts = new MobGoalFacts(100L + i, FAR_SQ,
                    Long.MIN_VALUE, f[0], f[1], f[2], f[3], f[4], f[5],
                    f[6], f[7], f[8], f[9]);
            for (long tick = 0; tick < 30; tick++) {
                check(gate.decide(facts, tick) == MobGoalDecision.RUN,
                        "exemption flag " + i + " always runs");
            }
        }
        check(gate.counters().exemptRuns() == 300, "exempt runs counted");

        // Recently hurt far mob runs; after the window it may hold.
        MobGoalFacts hurt = new MobGoalFacts(999L, FAR_SQ, 1000L,
                false, false, false, false, false, false, false, false,
                false, false);
        check(gate.decide(hurt, 1000L) == MobGoalDecision.RUN,
                "just-hurt mob runs");
        check(gate.decide(hurt, 1050L) == MobGoalDecision.RUN,
                "hurt inside window runs");
    }

    private static void farBandHoldsButNeverStarves() {
        MobGoalGate gate = enabledGate();
        long lastRun = -1;
        long maxGap = 0;
        int runs = 0;
        int holds = 0;
        for (long tick = 0; tick < 400; tick++) {
            MobGoalDecision d = gate.decide(MobGoalFacts.plain(42L, FAR_SQ), tick);
            if (d == MobGoalDecision.RUN) {
                runs++;
                if (lastRun >= 0) {
                    maxGap = Math.max(maxGap, tick - lastRun);
                }
                lastRun = tick;
            } else {
                holds++;
            }
        }
        check(holds > 0, "far mob is sometimes held when enabled");
        check(runs > 0, "far mob still runs");
        check(maxGap <= MobGoalSettings.DEFAULT_MAX_SKIP,
                "gap between AI steps bounded by maxSkip, got " + maxGap);
        check(gate.counters().periodHolds() > 0, "period holds counted");
    }

    private static void budgetCapsAndClassifies() {
        // Period 1 in the mid band, budget 2: after first-sighting runs,
        // only 2 of 10 mobs are admitted per tick, rest are budget holds.
        MobGoalSettings settings = new MobGoalSettings(true, 48.0, 1,
                96.0, 1, 1000, 100L, 2);
        MobGoalGate gate = new MobGoalGate(settings);
        for (long id = 0; id < 10; id++) {
            check(gate.decide(MobGoalFacts.plain(id, MID_SQ), 0L)
                    == MobGoalDecision.RUN, "first sighting runs");
        }
        int ran = 0;
        int held = 0;
        for (long id = 0; id < 10; id++) {
            if (gate.decide(MobGoalFacts.plain(id, MID_SQ), 1L)
                    == MobGoalDecision.RUN) {
                ran++;
            } else {
                held++;
            }
        }
        check(ran == 2 && held == 8, "budget caps admissions, got " + ran);
        check(gate.counters().budgetHolds() == 8, "budget holds classified");
        check(gate.counters().throttleDeferrals() == 8,
                "throttle deferrals exposed");
    }

    private static void maxSkipForcesRun() {
        // Absurd period, tight max-skip: the bound, not the period, wins.
        MobGoalSettings settings = new MobGoalSettings(true, 48.0, 500,
                96.0, 500, 10, 100L, 256);
        MobGoalGate gate = new MobGoalGate(settings);
        long lastRun = -1;
        long maxGap = 0;
        for (long tick = 0; tick < 200; tick++) {
            if (gate.decide(MobGoalFacts.plain(5L, FAR_SQ), tick)
                    == MobGoalDecision.RUN) {
                if (lastRun >= 0) {
                    maxGap = Math.max(maxGap, tick - lastRun);
                }
                lastRun = tick;
            }
        }
        check(maxGap <= 10, "maxSkip bound holds, got gap " + maxGap);
        check(gate.counters().forcedRuns() > 0, "forced runs counted");
    }

    private static void invalidFactsFailOpen() {
        MobGoalGate gate = enabledGate();
        check(gate.decide(null, 0L) == MobGoalDecision.RUN, "null facts run");
        check(gate.decide(MobGoalFacts.plain(3L, Double.NaN), 1L)
                == MobGoalDecision.RUN, "NaN distance runs");
        check(gate.decide(MobGoalFacts.plain(3L, -1.0), 2L)
                == MobGoalDecision.RUN, "negative distance runs");
        check(gate.counters().failOpens() == 3, "fail-opens counted");
        check(!gate.tripped(), "invalid facts do not trip the gate");
        // No player at all (MAX_VALUE) is valid input: far band.
        MobGoalDecision d = gate.decide(
                MobGoalFacts.plain(4L, Double.MAX_VALUE), 3L);
        check(d == MobGoalDecision.RUN, "no-player first sighting runs");
    }

    private static void forgetAndClearBoundState() {
        MobGoalGate gate = enabledGate();
        for (long id = 0; id < 50; id++) {
            gate.decide(MobGoalFacts.plain(id, FAR_SQ), 0L);
        }
        check(gate.trackedMobs() == 50, "state tracked per mob");
        for (long id = 0; id < 50; id++) {
            gate.forget(id);
        }
        check(gate.trackedMobs() == 0, "forget drops state");
        gate.decide(MobGoalFacts.plain(1L, FAR_SQ), 1L);
        gate.clear();
        check(gate.trackedMobs() == 0, "clear drops all state");
        check(gate.counters().trackedMobs() == 0, "tracked count in snapshot");
    }

    private static void disableAfterEnableRunsVanilla() {
        MobGoalGate gate = enabledGate();
        boolean heldOnce = false;
        for (long tick = 0; tick < 100 && !heldOnce; tick++) {
            heldOnce = gate.decide(MobGoalFacts.plain(8L, FAR_SQ), tick)
                    == MobGoalDecision.HOLD_AI_STEP;
        }
        check(heldOnce, "enabled gate holds far mob at least once");
        gate.setEnabled(false);
        for (long tick = 100; tick < 150; tick++) {
            check(gate.decide(MobGoalFacts.plain(8L, FAR_SQ), tick)
                    == MobGoalDecision.RUN, "disabled again: vanilla");
        }
    }

    private static void countersAddUp() {
        MobGoalGate gate = enabledGate();
        for (long tick = 0; tick < 200; tick++) {
            for (long id = 0; id < 20; id++) {
                double distSq = id % 3 == 0 ? NEAR_SQ
                        : id % 3 == 1 ? MID_SQ : FAR_SQ;
                gate.decide(MobGoalFacts.plain(id, distSq), tick);
            }
        }
        MobGoalGate.Counters c = gate.counters();
        check(c.decided() == 4000, "all decisions counted");
        check(c.runTotal() + c.heldTotal() == c.decided(),
                "run + held == decided");
        check(c.heldTotal() == c.periodHolds() + c.budgetHolds(),
                "holds classified period/budget");
        check(c.throttleEvaluations() > 0, "throttle evaluations exposed");
    }
}
