package com.arzh.vexor.world;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plain-Java test harness (no framework). Run:
 * java -cp <classes> com.arzh.vexor.world.NoiseWiringTests
 *
 * Covers the lane-8 contract: default state is plain host sampling,
 * memoisation serves bit-identical host values only under attestation
 * with a complete key, the own-field experiment is default-off and
 * cannot poison the memo, and every optimisation-layer failure fails
 * open to the host exactly once.
 */
public final class NoiseWiringTests {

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
        defaultStateIsPlainHostSampling();
        unverifiedMemoisationIsRefused();
        attestedMemoIsBitIdenticalAndHits();
        contextKeyAndEpochSeparateEntries();
        negativeZeroIsDistinctKey();
        nanBypassesMemo();
        experimentDefaultOffAndLabelled();
        experimentValuesNeverPoisonMemo();
        experimentFailureFailsOpenAndTrips();
        memoFailureFailsOpenTripsAndRearms();
        hostFailurePropagatesOnceWithoutTripping();
        boundedUnderFlood();
        statusLineSpellsOutExperiment();
        System.out.println("NoiseWiringTests: " + checks + " checks, "
                + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("NoiseWiringTests: all " + checks + " checks passed");
    }

    /** A host stand-in: deterministic, counts its own calls. */
    private static SampleSource countingHost(AtomicInteger calls, double salt) {
        return (x, y, z) -> {
            calls.incrementAndGet();
            return Math.sin(x * 1.7 + salt) + Math.cos(y * 0.3 - z) + salt;
        };
    }

    private static void defaultStateIsPlainHostSampling() {
        AtomicInteger hostCalls = new AtomicInteger();
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(
                countingHost(hostCalls, 1.0), new OctaveStack(7L, 3), 64, counters);
        double a = wiring.sample(11L, 1.5, 2.5, 3.5);
        double b = wiring.sample(11L, 1.5, 2.5, 3.5);
        check(sameBits(a, b), "default deterministic");
        check(hostCalls.get() == 2, "default: host called every time, got " + hostCalls.get());
        check(!wiring.isMemoisationActive(), "default: memo inactive");
        check(!wiring.isExperimentEnabled(), "default: experiment off");
        var s = counters.snapshot();
        check(s.memoHits() == 0 && s.memoMisses() == 0, "default: memo untouched");
        check(s.experimentalSamples() == 0, "default: no experimental samples");
        check(s.queries() == 2 && s.hostDirectSamples() == 2, "default: counters");
    }

    private static void unverifiedMemoisationIsRefused() {
        AtomicInteger hostCalls = new AtomicInteger();
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(countingHost(hostCalls, 2.0), 64, counters);
        wiring.requestMemoisation(HostPurity.UNVERIFIED);
        wiring.sample(1L, 4, 5, 6);
        wiring.sample(1L, 4, 5, 6);
        check(hostCalls.get() == 2, "unverified: host called every time");
        check(!wiring.isMemoisationActive(), "unverified: memo inactive");
        var s = counters.snapshot();
        check(s.memoRefusedUnverified() == 2, "unverified: refusals counted");
        check(s.memoHits() == 0 && s.memoMisses() == 0, "unverified: no memo lookups");
    }

    private static void attestedMemoIsBitIdenticalAndHits() {
        AtomicInteger hostCalls = new AtomicInteger();
        SampleSource host = countingHost(hostCalls, 3.0);
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(host, 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        check(wiring.isMemoisationActive(), "attested: memo active");
        double first = wiring.sample(9L, 1.25, -2.5, 3.75);
        int callsAfterFirst = hostCalls.get();
        double second = wiring.sample(9L, 1.25, -2.5, 3.75);
        check(sameBits(first, second), "attested: hit bit-identical");
        check(hostCalls.get() == callsAfterFirst, "attested: hit skips host");
        check(sameBits(first, host.sample(1.25, -2.5, 3.75)),
                "attested: value is the host value");
        var s = counters.snapshot();
        check(s.memoHits() == 1 && s.memoMisses() == 1, "attested: hit/miss counted");
        check(s.memoHitRate() == 0.5, "attested: hit rate");
    }

    private static void contextKeyAndEpochSeparateEntries() {
        // Host whose value depends on state the adapter folds into the
        // context key / epoch: same coordinates, different values.
        AtomicInteger hostCalls = new AtomicInteger();
        double[] state = {100.0};
        SampleSource host = (x, y, z) -> {
            hostCalls.incrementAndGet();
            return x + state[0];
        };
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(host, 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);

        check(wiring.sample(1L, 1, 0, 0) == 101.0, "context 1 value");
        state[0] = 200.0;
        check(wiring.sample(2L, 1, 0, 0) == 201.0,
                "different context key does not serve context 1 entry");
        check(wiring.sample(1L, 1, 0, 0) == 101.0,
                "context 1 entry still its own value within epoch");

        long before = wiring.epoch();
        long after = wiring.advanceEpoch();
        check(after == before + 1, "epoch advances by one");
        check(wiring.sample(1L, 1, 0, 0) == 201.0,
                "new epoch recomputes instead of serving stale entry");
        check(counters.snapshot().epochAdvances() == 1, "epoch advance counted");
    }

    private static void negativeZeroIsDistinctKey() {
        AtomicInteger hostCalls = new AtomicInteger();
        SampleSource host = (x, y, z) -> {
            hostCalls.incrementAndGet();
            return 1.0 / x; // +Infinity for 0.0, -Infinity for -0.0
        };
        NoiseWiring wiring = new NoiseWiring(host, 64, new NoiseWiringCounters());
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        check(wiring.sample(0L, 0.0, 0, 0) == Double.POSITIVE_INFINITY, "+0.0 value");
        check(wiring.sample(0L, -0.0, 0, 0) == Double.NEGATIVE_INFINITY,
                "-0.0 not served the +0.0 entry");
        check(hostCalls.get() == 2, "-0.0 was a miss, host called");
    }

    private static void nanBypassesMemo() {
        AtomicInteger hostCalls = new AtomicInteger();
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(countingHost(hostCalls, 0.0), 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        double v = wiring.sample(0L, Double.NaN, 0, 0);
        check(Double.isNaN(v), "NaN propagates from host");
        var s = counters.snapshot();
        check(s.memoBypassedNaN() == 1, "NaN bypass counted");
        check(s.memoHits() == 0 && s.memoMisses() == 0, "NaN never a memo lookup");
    }

    private static void experimentDefaultOffAndLabelled() {
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(
                (x, y, z) -> 42.0, new OctaveStack(5L, 2), 64, counters);
        check(wiring.experiment() != null, "experiment wired when own field given");
        check(!wiring.experiment().isEnabled(), "experiment default off");
        check(OwnFieldExperiment.LABEL.contains("EXPERIMENTAL")
                        && OwnFieldExperiment.LABEL.contains("default off")
                        && OwnFieldExperiment.LABEL.contains("values differ"),
                "label states experimental/default-off/values-differ");
        boolean refused = false;
        try {
            wiring.experiment().sample(0, 0, 0);
        } catch (IllegalStateException expected) {
            refused = true;
        }
        check(refused, "direct sample while disabled refused loudly");
        check(wiring.sample(0L, 0, 0, 0) == 42.0,
                "host value served while experiment off");

        NoiseWiring safeOnly = new NoiseWiring((x, y, z) -> 1.0, 64,
                new NoiseWiringCounters());
        check(safeOnly.experiment() == null, "safe-only wiring has no experiment");
        check(!safeOnly.isExperimentEnabled(), "safe-only experiment never enabled");
    }

    private static void experimentValuesNeverPoisonMemo() {
        AtomicInteger hostCalls = new AtomicInteger();
        SampleSource host = countingHost(hostCalls, 9.0);
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(host, new OctaveStack(5L, 2), 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);

        double hostValue = wiring.sample(3L, 2, 2, 2); // memoised host value
        wiring.experiment().enableAfterAcknowledgingValuesDiffer();
        double experimental = wiring.sample(3L, 2, 2, 2);
        check(!sameBits(experimental, hostValue),
                "experiment serves own-field value, not host value");
        check(!wiring.isMemoisationActive(),
                "memo reported inactive while experiment on");
        wiring.experiment().disable();
        double after = wiring.sample(3L, 2, 2, 2);
        check(sameBits(after, hostValue),
                "after experiment off, host value again (memo unpoisoned)");
        var s = counters.snapshot();
        check(s.experimentalSamples() == 1, "experimental sample counted");
    }

    private static void experimentFailureFailsOpenAndTrips() {
        NoiseWiringCounters counters = new NoiseWiringCounters();
        SampleSource brokenOwnField = (x, y, z) -> {
            throw new IllegalStateException("simulated own-field failure");
        };
        NoiseWiring wiring = new NoiseWiring((x, y, z) -> 7.0, brokenOwnField, 64, counters);
        wiring.experiment().enableAfterAcknowledgingValuesDiffer();
        check(wiring.sample(0L, 1, 1, 1) == 7.0,
                "experiment failure fails open to host value");
        check(!wiring.isExperimentEnabled(), "experiment tripped off after failure");
        check(wiring.sample(0L, 1, 1, 1) == 7.0, "post-trip host value");
        var s = counters.snapshot();
        check(s.experimentalFailures() == 1 && s.failOpens() == 1,
                "experiment failure + fail-open counted");
    }

    private static void memoFailureFailsOpenTripsAndRearms() {
        AtomicInteger hostCalls = new AtomicInteger();
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(countingHost(hostCalls, 4.0), 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        wiring.memo().preLookupHook = () -> {
            throw new IllegalStateException("simulated memo-layer failure");
        };
        double v = wiring.sample(0L, 1, 2, 3);
        check(Double.isFinite(v), "memo failure fails open to host value");
        check(hostCalls.get() == 1, "fail-open calls host exactly once");
        check(wiring.isMemoTripped(), "memo tripped after failure");
        check(!wiring.isMemoisationActive(), "tripped memo inactive");
        wiring.sample(0L, 1, 2, 3);
        check(hostCalls.get() == 2, "tripped memo bypassed, host direct");
        var s = counters.snapshot();
        check(s.memoFailures() == 1 && s.memoTrips() == 1 && s.failOpens() == 1,
                "memo failure/trip/fail-open counted");

        wiring.memo().preLookupHook = () -> { };
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        check(!wiring.isMemoTripped() && wiring.isMemoisationActive(),
                "explicit re-request re-arms memo");
        wiring.sample(0L, 1, 2, 3);
        int calls = hostCalls.get();
        wiring.sample(0L, 1, 2, 3);
        check(hostCalls.get() == calls, "re-armed memo hits again");
    }

    private static void hostFailurePropagatesOnceWithoutTripping() {
        AtomicInteger hostCalls = new AtomicInteger();
        SampleSource failingHost = (x, y, z) -> {
            hostCalls.incrementAndGet();
            throw new IllegalStateException("simulated host failure");
        };
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(failingHost, 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        boolean propagated = false;
        try {
            wiring.sample(0L, 1, 1, 1);
        } catch (IllegalStateException expected) {
            propagated = "simulated host failure".equals(expected.getMessage());
        }
        check(propagated, "host failure propagates unwrapped");
        check(hostCalls.get() == 1, "host called exactly once, no fail-open retry");
        check(!wiring.isMemoTripped(), "host failure does not trip memo");
        check(counters.snapshot().hostFailures() == 1, "host failure counted");
        check(counters.snapshot().failOpens() == 0, "no fail-open for host failure");
    }

    private static void boundedUnderFlood() {
        AtomicInteger hostCalls = new AtomicInteger();
        SampleSource host = countingHost(hostCalls, 6.0);
        NoiseWiringCounters counters = new NoiseWiringCounters();
        NoiseWiring wiring = new NoiseWiring(host, 64, counters);
        wiring.requestMemoisation(HostPurity.PURE_WITHIN_EPOCH);
        for (int i = 0; i < 5000; i++) {
            double x = i * 1.37, y = i * 0.71, z = -i * 0.53;
            check(sameBits(wiring.sample(i % 7, x, y, z), host.sample(x, y, z)),
                    "flood value exact at i=" + i);
        }
        check(wiring.memo().slotCount() == 64, "table bound respected after flood");
        check(counters.snapshot().memoReplacements() > 0, "replacements counted");
        boolean rejected = false;
        try {
            new HostFieldMemo(host, HostFieldMemo.MAX_SLOTS + 1, counters);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected, "over-cap slots rejected");
    }

    private static void statusLineSpellsOutExperiment() {
        NoiseWiring wiring = new NoiseWiring(
                (x, y, z) -> 0.0, new OctaveStack(1L, 1), 64,
                new NoiseWiringCounters());
        String off = wiring.statusLine();
        check(off.contains("experiment OFF"), "status line: experiment off spelled out");
        wiring.experiment().enableAfterAcknowledgingValuesDiffer();
        String on = wiring.statusLine();
        check(on.contains("EXPERIMENTAL") && on.contains("CURRENTLY ON"),
                "status line: experiment on carries the label");
    }
}
