package com.arzh.vexor.tick;

/**
 * Lane 10 plain-Java harness (no framework). Run:
 * java -cp <classes> com.arzh.vexor.tick.EntitySkipGateTests
 * Classes needed: src/main tick package + lane10 pure tick package.
 */
public final class EntitySkipGateTests {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    private static double sq(double blocks) {
        return blocks * blocks;
    }

    public static void main(String[] args) {
        defaultOffBothGates();
        switchesIndependent();
        modeIsolation();
        adapterExemptAlwaysRuns();
        exemptionsAnyOneWins();
        hurtTrackerWindowAndBounds();
        countersAndSnapshot();
        invalidFactsFailOpenThroughGate();

        System.out.println("EntitySkipGateTests: " + checks + " checks, "
                + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void defaultOffBothGates() {
        EntitySkipGate tick = SkipGateSettings.tickGate(false);
        EntitySkipGate render = SkipGateSettings.renderGate(false);
        check(!tick.enabled() && !render.enabled(),
                "both switches off -> both gates disabled (default)");
        for (long t = 0; t < 32; t++) {
            check(tick.shouldTick(EntityFacts.plain(1, sq(500)), false, t),
                    "default-off tick runs t=" + t);
            check(render.shouldRender(EntityFacts.plain(1, sq(500)), false, t),
                    "default-off render runs t=" + t);
        }
        check(tick.snapshot().evaluated() == 0
                        && tick.snapshot().decided() == 0,
                "disabled gate never touches coordinator (zero overhead path)");
        check(render.snapshot().vetoed() == 0, "default-off: no vetoes");
    }

    private static void switchesIndependent() {
        EntitySkipGate tickOn = SkipGateSettings.tickGate(true);
        EntitySkipGate renderOff = SkipGateSettings.renderGate(false);
        boolean tickVetoed = false;
        for (long t = 0; t < 16; t++) {
            if (!tickOn.shouldTick(EntityFacts.plain(42, sq(500)), false, t)) {
                tickVetoed = true;
            }
            check(renderOff.shouldRender(
                            EntityFacts.plain(42, sq(500)), false, t),
                    "render switch off: render always runs t=" + t);
        }
        check(tickVetoed, "tick switch on: far entity tick vetoed sometimes");
        check(tickOn.settings().enabled()
                        && !renderOff.settings().enabled(),
                "switches map to independent settings");
        check(SkipGateSettings.forTickSwitch(true).nearRadiusBlocks()
                        == SkipSettings.DEFAULT_NEAR_RADIUS,
                "radii keep SkipSettings defaults, no invented config");
    }

    private static void modeIsolation() {
        EntitySkipGate renderGate = SkipGateSettings.renderGate(true);
        EntitySkipGate tickGate = SkipGateSettings.tickGate(true);
        for (long t = 0; t < 16; t++) {
            check(renderGate.shouldTick(
                            EntityFacts.plain(42, sq(500)), false, t),
                    "render gate never vetoes tick t=" + t);
            check(tickGate.shouldRender(
                            EntityFacts.plain(42, sq(500)), false, t),
                    "tick gate never vetoes render t=" + t);
        }
        boolean renderVetoed = false;
        for (long t = 0; t < 16; t++) {
            if (!renderGate.shouldRender(
                    EntityFacts.plain(42, sq(500)), false, t)) {
                renderVetoed = true;
            }
        }
        check(renderVetoed, "render gate vetoes far render when enabled");
    }

    private static void adapterExemptAlwaysRuns() {
        EntitySkipGate tick = SkipGateSettings.tickGate(true);
        EntitySkipGate render = SkipGateSettings.renderGate(true);
        for (long t = 0; t < 16; t++) {
            check(tick.shouldTick(EntityFacts.plain(7, sq(500)), true, t),
                    "adapter-exempt tick runs t=" + t);
            check(render.shouldRender(EntityFacts.plain(7, sq(500)), true, t),
                    "adapter-exempt render runs t=" + t);
        }
        check(tick.snapshot().adapterExempt() == 16, "adapter exempt counted");
        check(tick.snapshot().evaluated() == 0,
                "adapter-exempt bypasses coordinator/budget");
        // Structural exemptions still enforced by coordinator itself.
        EntityFacts boss = new EntityFacts(9, sq(500), Long.MIN_VALUE,
                false, true, false, false, false);
        EntityFacts leashed = new EntityFacts(10, sq(500), Long.MIN_VALUE,
                false, false, false, true, false);
        EntityFacts vehicle = new EntityFacts(11, sq(500), Long.MIN_VALUE,
                false, false, false, false, true);
        EntityFacts player = new EntityFacts(12, sq(500), Long.MIN_VALUE,
                true, false, false, false, false);
        for (long t = 0; t < 16; t++) {
            check(tick.shouldTick(boss, false, t), "boss runs t=" + t);
            check(tick.shouldTick(leashed, false, t), "leashed runs t=" + t);
            check(tick.shouldTick(vehicle, false, t), "in-vehicle runs t=" + t);
            check(tick.shouldTick(player, false, t), "player runs t=" + t);
            check(render.shouldRender(boss, false, t),
                    "boss renders t=" + t);
        }
    }

    private static void exemptionsAnyOneWins() {
        check(!AdapterExemptions.NONE.anyExempt(), "NONE not exempt");
        boolean[][] singles = new boolean[11][11];
        for (int i = 0; i < 11; i++) {
            singles[i][i] = true;
            boolean[] b = singles[i];
            AdapterExemptions e = new AdapterExemptions(b[0], b[1], b[2],
                    b[3], b[4], b[5], b[6], b[7], b[8], b[9], b[10]);
            check(e.anyExempt(), "single exemption #" + i + " exempts");
        }
    }

    private static void hurtTrackerWindowAndBounds() {
        HurtTracker tracker = new HurtTracker(100);
        check(tracker.lastHurtTick(5, 1000) == Long.MIN_VALUE,
                "unknown id -> sentinel");
        tracker.record(5, 1000);
        check(tracker.lastHurtTick(5, 1000) == 1000, "hurt tick recorded");
        check(tracker.lastHurtTick(5, 1100) == 1000,
                "window edge still tracked");
        check(tracker.lastHurtTick(5, 1101) == Long.MIN_VALUE,
                "past window expires to sentinel");
        tracker.record(6, 2000);
        tracker.forget(6);
        check(tracker.lastHurtTick(6, 2000) == Long.MIN_VALUE,
                "forget on leave");
        tracker.record(7, 2000);
        tracker.clear();
        check(tracker.size() == 0, "clear on unload");
        // End to end: tracked hurt exempts through the gate.
        EntitySkipGate tick = SkipGateSettings.tickGate(true);
        tracker.record(42, 500);
        EntityFacts hurtFar = new EntityFacts(42, sq(500),
                tracker.lastHurtTick(42, 550),
                false, false, false, false, false);
        check(tick.shouldTick(hurtFar, false, 550),
                "recently hurt far entity runs through gate");
        boolean threw = false;
        try {
            new HurtTracker(-1);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        check(threw, "negative window rejected");
    }

    private static void countersAndSnapshot() {
        EntitySkipGate tick = SkipGateSettings.tickGate(true);
        for (long t = 0; t < 16; t++) {
            tick.shouldTick(EntityFacts.plain(42, sq(500)), false, t);
        }
        tick.recordHandlerFailure();
        EntitySkipGate.Snapshot s = tick.snapshot();
        check(s.evaluated() == 16 && s.decided() == 16,
                "evaluated == decided");
        check(s.vetoed() == s.skippedTick(), "vetoed == coordinator tick skips");
        check(s.vetoed() > 0 && s.vetoed() < 16,
                "far entity staggered, not frozen: vetoed=" + s.vetoed());
        check(s.handlerFailures() == 1, "handler failure counted");
        check(s.describe().contains("entitySkip[TICK"),
                "snapshot describes itself for logs/overlay");
        check(!s.tripped(), "healthy gate not tripped");
        tick.resetAfterFailure();
        check(!tick.tripped(), "reset on healthy gate is harmless");
    }

    private static void invalidFactsFailOpenThroughGate() {
        EntitySkipGate tick = SkipGateSettings.tickGate(true);
        check(tick.shouldTick(null, false, 0), "null facts run");
        check(tick.shouldTick(EntityFacts.plain(1, Double.NaN), false, 0),
                "NaN distance (no viewer) runs");
        check(tick.shouldTick(EntityFacts.plain(1, -1), false, 0),
                "negative distance runs");
        check(tick.snapshot().failOpens() >= 2,
                "invalid facts counted as fail-open");
    }
}
