package com.arzh.vexor.world;

/**
 * Plain-Java test harness (no framework). Run:
 * java -cp <classes> com.arzh.vexor.world.WorldNoiseTests
 */
public final class WorldNoiseTests {

    private static int checks;
    private static int failures;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }

    private static boolean sameBits(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    public static void main(String[] args) {
        determinismAcrossInstances();
        differentSeedsDiffer();
        continuitySanity();
        rangeSanity();
        octaveEdgeCases();
        memoHitIdenticalAndBounded();
        memoNaNNotCached();
        batchMatchesSingle();
        failOpenOnThrowingDelegate();
        gateOffBypassesMemo();
        farCoordinatesStable();
        System.out.println("WorldNoiseTests: " + checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("WorldNoiseTests: all " + checks + " checks passed");
    }

    private static void determinismAcrossInstances() {
        OctaveStack a = new OctaveStack(123456789L, 4);
        OctaveStack b = new OctaveStack(123456789L, 4);
        double[][] points = {
                {0, 0, 0}, {1.5, -2.25, 3.75}, {-100.125, 64, 200.5},
                {12345.678, -9.5, -9876.5}, {0.001, 0.002, 0.003},
        };
        for (double[] p : points) {
            check(sameBits(a.sample(p[0], p[1], p[2]), b.sample(p[0], p[1], p[2])),
                    "determinism at " + p[0] + "," + p[1] + "," + p[2]);
            check(sameBits(a.sample(p[0], p[1], p[2]), a.sample(p[0], p[1], p[2])),
                    "repeat determinism");
        }
        GradientField g1 = new GradientField(-42L);
        GradientField g2 = new GradientField(-42L);
        check(sameBits(g1.sample(3.3, 4.4, 5.5), g2.sample(3.3, 4.4, 5.5)),
                "gradient field determinism");
    }

    private static void differentSeedsDiffer() {
        OctaveStack a = new OctaveStack(1L, 3);
        OctaveStack b = new OctaveStack(2L, 3);
        int differing = 0;
        for (int i = 0; i < 50; i++) {
            if (!sameBits(a.sample(i * 0.37, i * 0.11, -i * 0.53),
                    b.sample(i * 0.37, i * 0.11, -i * 0.53))) {
                differing++;
            }
        }
        check(differing > 40, "different seeds mostly differ, got " + differing + "/50");
    }

    private static void continuitySanity() {
        OctaveStack field = new OctaveStack(777L, 4);
        double base = field.sample(10.0, 20.0, 30.0);
        double near = field.sample(10.001, 20.0, 30.0);
        check(Math.abs(base - near) < 0.01,
                "nearby points near values: " + base + " vs " + near);
        // Walk a line; no jumps larger than the step can justify.
        double prev = field.sample(0, 0, 0);
        double maxJump = 0;
        for (int i = 1; i <= 200; i++) {
            double v = field.sample(i * 0.05, 0, 0);
            maxJump = Math.max(maxJump, Math.abs(v - prev));
            prev = v;
        }
        check(maxJump < 0.2, "line walk max jump " + maxJump);
    }

    private static void rangeSanity() {
        OctaveStack field = new OctaveStack(2026L, 6);
        double maxAbs = 0;
        for (int i = 0; i < 5000; i++) {
            double v = field.sample(i * 0.613, (i % 97) * 0.37, -i * 0.291);
            maxAbs = Math.max(maxAbs, Math.abs(v));
            check(Double.isFinite(v), "finite value");
        }
        // Documented bound is ~1 with rare slight excess; 1.25 is a loose
        // sanity ceiling that would catch a scaling bug, not a guarantee.
        check(maxAbs <= 1.25, "range sanity maxAbs=" + maxAbs);
        check(maxAbs > 0.3, "field actually varies, maxAbs=" + maxAbs);
    }

    private static void octaveEdgeCases() {
        check(throwsIae(() -> new OctaveStack(1L, 0)), "0 octaves rejected");
        check(throwsIae(() -> new OctaveStack(1L, -1)), "negative octaves rejected");
        check(throwsIae(() -> new OctaveStack(1L, OctaveStack.MAX_OCTAVES + 1)),
                "over-cap octaves rejected");
        check(throwsIae(() -> new OctaveStack(1L, 2, 0.0, 0.5)), "zero lacunarity rejected");
        check(throwsIae(() -> new OctaveStack(1L, 2, 2.0, Double.NaN)),
                "NaN persistence rejected");
        OctaveStack one = new OctaveStack(9L, 1);
        check(Double.isFinite(one.sample(1, 2, 3)), "single octave finite");
        OctaveStack max = new OctaveStack(9L, OctaveStack.MAX_OCTAVES);
        check(Double.isFinite(max.sample(1, 2, 3)), "max octaves finite");
    }

    private static boolean throwsIae(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    private static void memoHitIdenticalAndBounded() {
        FieldCounters counters = new FieldCounters();
        OctaveStack direct = new OctaveStack(555L, 4);
        NoiseMemo memo = new NoiseMemo(direct, 64, counters);
        check(memo.slotCount() == 64, "slot count rounded to power of two");
        double first = memo.sample(3.25, 4.5, 5.75);
        double second = memo.sample(3.25, 4.5, 5.75);
        check(sameBits(first, second), "memo hit identical value");
        check(sameBits(first, direct.sample(3.25, 4.5, 5.75)),
                "memo value identical to direct");
        check(counters.memoHits() == 1, "one hit counted");
        check(counters.memoMisses() == 1, "one miss counted");

        // Flood far beyond capacity: bound respected (fixed table), values
        // still exact vs direct, replacements counted.
        for (int i = 0; i < 5000; i++) {
            double x = i * 1.37, y = i * 0.71, z = -i * 0.53;
            check(sameBits(memo.sample(x, y, z), direct.sample(x, y, z)),
                    "flood value exact at i=" + i);
        }
        check(memo.slotCount() == 64, "bound respected after flood");
        check(counters.memoReplacements() > 0, "replacements counted");
        check(throwsIae(() -> new NoiseMemo(direct, 0, counters)), "0 slots rejected");
        check(throwsIae(() -> new NoiseMemo(direct, NoiseMemo.MAX_SLOTS + 1, counters)),
                "over-cap slots rejected");
        NoiseMemo odd = new NoiseMemo(direct, 100, counters);
        check(odd.slotCount() == 128, "100 slots rounds up to 128");
    }

    private static void memoNaNNotCached() {
        FieldCounters counters = new FieldCounters();
        NoiseMemo memo = new NoiseMemo(new OctaveStack(3L, 2), 16, counters);
        double v = memo.sample(Double.NaN, 0, 0);
        check(Double.isNaN(v), "NaN propagates");
        check(counters.memoHits() == 0 && counters.memoMisses() == 0,
                "NaN not counted as memo lookup");
    }

    private static void batchMatchesSingle() {
        FieldCounters counters = new FieldCounters();
        GuardedField guarded = new GuardedField(
                new OctaveStack(88L, 4), new FieldGate(), counters);
        BatchSampler batch = new BatchSampler(guarded, counters);
        double[] grid = new double[4 * 3 * 2];
        int written = batch.sampleGrid(0.5, 1.5, 2.5, 0.25, 0.5, 0.75, 4, 3, 2, grid);
        check(written == 24, "grid written count");
        OctaveStack direct = new OctaveStack(88L, 4);
        int i = 0;
        for (int z = 0; z < 2; z++) {
            for (int y = 0; y < 3; y++) {
                for (int x = 0; x < 4; x++) {
                    double expected = direct.sample(
                            0.5 + x * 0.25, 1.5 + y * 0.5, 2.5 + z * 0.75);
                    check(sameBits(grid[i++], expected), "grid value exact");
                }
            }
        }
        double[] points = {0, 0, 0, 1.5, 2.5, 3.5, -4.5, 5.5, -6.5};
        double[] out = new double[3];
        check(batch.samplePoints(points, out) == 3, "points written count");
        check(sameBits(out[1], direct.sample(1.5, 2.5, 3.5)), "point value exact");
        check(counters.batchCalls() == 2, "batch calls counted");
        check(counters.batchSamples() == 27, "batch samples counted");
        check(throwsIae(() -> batch.sampleGrid(0, 0, 0, 1, 1, 1, 10, 10, 10, new double[4])),
                "undersized grid out rejected");
        check(throwsIae(() -> batch.samplePoints(new double[4], new double[2])),
                "non-triple points rejected");
    }

    private static void failOpenOnThrowingDelegate() {
        FieldCounters counters = new FieldCounters();
        FieldGate gate = new FieldGate();
        OctaveStack real = new OctaveStack(99L, 3);
        // Optimised path throws on first memoised call via a source that
        // fails once then works; direct fallback is the same source, so
        // GuardedField must still return the real value on retry path.
        // Here we model a memo-layer failure with a wrapper whose first
        // call throws and subsequent calls delegate.
        int[] calls = {0};
        SampleSource flaky = (x, y, z) -> {
            if (calls[0]++ == 0) {
                throw new IllegalStateException("simulated optimised-path failure");
            }
            return real.sample(x, y, z);
        };
        GuardedField guarded = new GuardedField(flaky, 64, gate, counters, true);
        double v = guarded.sample(1.25, 2.5, 3.75);
        check(sameBits(v, real.sample(1.25, 2.5, 3.75)),
                "fail-open returns direct value");
        check(counters.failures() == 1, "failure counted");
        check(counters.fallbacks() == 1, "fallback counted");
        check(!gate.isEnabled(), "gate tripped after failure");
        // Subsequent queries go direct and stay exact.
        check(sameBits(guarded.sample(4, 5, 6), real.sample(4, 5, 6)),
                "post-trip direct value exact");
    }

    private static void gateOffBypassesMemo() {
        FieldCounters counters = new FieldCounters();
        FieldGate gate = new FieldGate();
        gate.setEnabled(false);
        GuardedField guarded = new GuardedField(
                new OctaveStack(7L, 2), gate, counters);
        double a = guarded.sample(1, 2, 3);
        double b = guarded.sample(1, 2, 3);
        check(sameBits(a, b), "gate-off deterministic");
        check(counters.memoHits() == 0 && counters.memoMisses() == 0,
                "gate-off never touches memo");
        check(counters.queries() == 2, "queries still counted");
    }

    private static void farCoordinatesStable() {
        OctaveStack field = new OctaveStack(424242L, 4);
        double v1 = field.sample(30_000_000.5, 320.0, -30_000_000.5);
        double v2 = field.sample(30_000_000.5, 320.0, -30_000_000.5);
        check(Double.isFinite(v1), "world-border value finite");
        check(sameBits(v1, v2), "world-border deterministic");
    }
}
