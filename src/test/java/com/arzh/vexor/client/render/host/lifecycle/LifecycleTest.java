package com.arzh.vexor.client.render.host.lifecycle;

import com.arzh.vexor.client.render.bake.BakeOutcome;
import com.arzh.vexor.client.render.bake.SectionRef;
import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.host.lifecycle.RendererOwnership.Owner;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Plain main-method tests for lifecycle. Run: java LifecycleTest */
public final class LifecycleTest {

    private static int failures;

    private static void check(boolean condition, String name) {
        System.out.println((condition ? "PASS " : "FAIL ") + name);
        if (!condition) {
            failures++;
        }
    }

    public static void main(String[] args) throws Exception {
        xorMatrix();
        listenerOnlyOnChange();
        concurrentEvaluateKeepsSingleOwner();
        failOpenTripsAndResetRearms();
        failOpenThresholdAndCooldown();
        borderInvalidationCounts();
        coalescingDrainAndGeneration();
        chunkUnloadAndDimensionClear();
        handoffBudgetAndStaleDrop();
        handoffBoundedAndTimeBudget();
        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILURES");
        if (failures != 0) {
            System.exit(1);
        }
    }

    // ---- RendererOwnership ----

    private static void xorMatrix() {
        // enabled x majiumActive -> exactly one owner, VEXOR only in (on, off)
        boolean[][] combos = {{true, false}, {true, true}, {false, false}, {false, true}};
        Owner[] expected = {Owner.VEXOR, Owner.MAJIUM, Owner.VANILLA, Owner.MAJIUM};
        for (int i = 0; i < combos.length; i++) {
            VexorSettings settings = new VexorSettings();
            settings.rendererEnabled = combos[i][0];
            AtomicBoolean majium = new AtomicBoolean(combos[i][1]);
            RendererOwnership ownership = new RendererOwnership(settings, majium::get);
            RendererOwnership.Decision decision = ownership.evaluate();
            check(decision.owner() == expected[i]
                            && ownership.current() == expected[i]
                            && decision.vexorActive() == (expected[i] == Owner.VEXOR)
                            && decision.reason() != null && !decision.reason().isBlank(),
                    "XOR enabled=" + combos[i][0] + " majium=" + combos[i][1]
                            + " -> " + expected[i] + " (" + decision.reason() + ")");
        }
        // Live flags: flipping settings/majium and re-evaluating moves ownership.
        VexorSettings settings = new VexorSettings();
        AtomicBoolean majium = new AtomicBoolean(false);
        RendererOwnership ownership = new RendererOwnership(settings, majium::get);
        check(ownership.tryActivateVexor(), "VEXOR activates when clear");
        majium.set(true);
        check(ownership.evaluate().owner() == Owner.MAJIUM && !ownership.isVexorActive(),
                "Majium appearing stands VEXOR down");
        majium.set(false);
        settings.rendererEnabled = false;
        check(ownership.evaluate().owner() == Owner.VANILLA,
                "settings off fails open to vanilla");
        // forceVanilla latch holds until a deliberate re-evaluate.
        settings.rendererEnabled = true;
        ownership.evaluate();
        ownership.forceVanilla("test trip");
        check(ownership.current() == Owner.VANILLA && ownership.isForcedVanilla(),
                "forceVanilla latches vanilla");
        check(ownership.evaluate().owner() == Owner.VEXOR && !ownership.isForcedVanilla(),
                "evaluate() re-arms after forceVanilla");
    }

    private static void listenerOnlyOnChange() {
        VexorSettings settings = new VexorSettings();
        RendererOwnership ownership = new RendererOwnership(settings, () -> false);
        List<String> events = new ArrayList<>();
        ownership.addListener((prev, next, reason) -> events.add(prev + "->" + next));
        ownership.addListener((prev, next, reason) -> {
            throw new RuntimeException("broken listener");
        });
        ownership.evaluate(); // VANILLA -> VEXOR
        ownership.evaluate(); // no change
        ownership.evaluate(); // no change
        settings.rendererEnabled = false;
        ownership.evaluate(); // VEXOR -> VANILLA
        check(events.equals(List.of("VANILLA->VEXOR", "VEXOR->VANILLA")),
                "listener fires only on change, broken listener isolated: " + events);
    }

    private static void concurrentEvaluateKeepsSingleOwner() throws Exception {
        AtomicBoolean majium = new AtomicBoolean(false);
        RendererOwnership ownership = new RendererOwnership(() -> true, majium::get);
        Thread[] threads = new Thread[8];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                for (int n = 0; n < 2_000; n++) {
                    majium.set(n % 2 == 0);
                    ownership.evaluate();
                }
            });
            threads[i].start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        majium.set(false);
        check(ownership.evaluate().owner() == Owner.VEXOR,
                "concurrent evaluate settles on exactly one owner");
    }

    // ---- FailOpenGuard ----

    private static void failOpenTripsAndResetRearms() {
        VexorSettings settings = new VexorSettings();
        RendererOwnership ownership = new RendererOwnership(settings, () -> false);
        ownership.evaluate();
        List<String> fallbackSignals = new ArrayList<>();
        FailOpenGuard guard = new FailOpenGuard(ownership, 1, 0L, fallbackSignals::add);

        check(guard.call("mesh", () -> "ok").filter("ok"::equals).isPresent(),
                "guard passes through success");
        check(guard.call("mesh", () -> {
            throw new IllegalStateException("boom");
        }).isEmpty(), "guard swallows exception as fail-open empty");
        check(guard.isTripped() && ownership.current() == Owner.VANILLA,
                "one failure trips guard and forces vanilla");
        check(fallbackSignals.size() == 1
                        && guard.lastErrorMessage().orElse("").contains("boom"),
                "fallback signalled once, last error recorded: "
                        + guard.lastErrorMessage().orElse("?"));

        AtomicInteger invocations = new AtomicInteger();
        check(guard.call("draw", () -> {
            invocations.incrementAndGet();
            return "never";
        }).isEmpty() && invocations.get() == 0 && guard.suppressedCalls() == 1,
                "tripped guard suppresses work without invoking it");
        check("vanilla".equals(guard.callOrFallback("draw", () -> "x", "vanilla")),
                "callOrFallback returns fallback while tripped");

        guard.reset();
        check(guard.isEnabled() && ownership.current() == Owner.VEXOR,
                "manual reset re-arms guard and re-evaluates ownership");
        check(guard.run("draw", () -> { }), "run() succeeds after reset");
        check(guard.totalFailures() == 1, "failure history kept after reset");
    }

    private static void failOpenThresholdAndCooldown() {
        AtomicLong clock = new AtomicLong(1_000L);
        FailOpenGuard guard = new FailOpenGuard(null, 3, 5_000L, clock::get, null);
        for (int i = 0; i < 2; i++) {
            guard.run("mesh", () -> {
                throw new RuntimeException("flaky");
            });
        }
        check(guard.isEnabled() && guard.consecutiveFailures() == 2,
                "below threshold stays enabled");
        guard.run("mesh", () -> { }); // success resets the streak
        check(guard.consecutiveFailures() == 0, "success resets consecutive count");
        for (int i = 0; i < 3; i++) {
            guard.run("mesh", () -> {
                throw new RuntimeException("flaky");
            });
        }
        check(guard.isTripped(), "threshold of 3 consecutive failures trips");
        clock.addAndGet(4_999L);
        check(guard.isTripped(), "still tripped before cooldown elapses");
        clock.addAndGet(1L);
        check(guard.isEnabled(), "cooldown expiry auto re-arms");
    }

    // ---- InvalidationTracker ----

    private static void borderInvalidationCounts() {
        InvalidationTracker tracker = new InvalidationTracker("overworld");
        // Section (0,0,0) spans blocks 0..15 on each axis.
        check(tracker.markBlockChanged(8, 8, 8) == 1, "centre block dirties 1 section");
        tracker.drainDirty();
        check(tracker.markBlockChanged(0, 8, 8) == 2, "face block (x=0) dirties 2");
        tracker.drainDirty();
        check(tracker.markBlockChanged(15, 15, 8) == 4, "edge block dirties 4");
        tracker.drainDirty();
        check(tracker.markBlockChanged(0, 0, 0) == 8, "corner block dirties 8");
        Set<SectionAddress> corner = tracker.drainDirty();
        check(corner.size() == 8
                        && corner.contains(new SectionAddress(0, 0, 0))
                        && corner.contains(new SectionAddress(-1, -1, -1)),
                "corner set spans home and -1 neighbours: " + corner.size());
        check(tracker.markBlockChanged(15, 15, 15) == 8
                        && tracker.snapshotDirty().contains(new SectionAddress(1, 1, 1)),
                "far corner dirties 8 toward +1 neighbours");
        tracker.drainDirty();
        // Negative block coords: block -1 is local 15 of section -1.
        check(tracker.markBlockChanged(-1, 8, 8) == 2
                        && tracker.snapshotDirty().contains(new SectionAddress(0, 0, 0)),
                "negative border block dirties across zero");
    }

    private static void coalescingDrainAndGeneration() {
        InvalidationTracker tracker = new InvalidationTracker("overworld");
        SectionAddress section = new SectionAddress(2, 3, 4);
        tracker.markSectionDirty(section);
        tracker.markSectionDirty(section);
        tracker.markBlockChanged(2 * 16 + 8, 3 * 16 + 8, 4 * 16 + 8);
        check(tracker.dirtyCount() == 1, "repeat marks coalesce to one dirty entry");

        long tokenAtSubmit = tracker.generationOf(section);
        Set<SectionAddress> drained = tracker.drainDirty();
        check(drained.equals(Set.of(section)) && tracker.dirtyCount() == 0,
                "drainDirty returns snapshot and clears");
        check(tracker.isCurrent(section, tokenAtSubmit),
                "token current while untouched after drain");
        tracker.markSectionDirty(section);
        check(!tracker.isCurrent(section, tokenAtSubmit),
                "new invalidation stales the captured token");
    }

    private static void chunkUnloadAndDimensionClear() {
        InvalidationTracker tracker = new InvalidationTracker("overworld");
        SectionAddress low = new SectionAddress(5, 0, 7);
        SectionAddress high = new SectionAddress(5, 9, 7);
        SectionAddress other = new SectionAddress(6, 0, 7);
        long lowToken = tracker.generationOf(low);
        long highToken = tracker.generationOf(high);
        tracker.markSectionsDirty(List.of(low, high, other));

        check(tracker.dropChunk(5, 7) == 2, "chunk unload drops its column sections");
        check(!tracker.isDirty(low) && !tracker.isDirty(high) && tracker.isDirty(other),
                "unloaded sections leave dirty set, other chunk stays");
        check(!tracker.isCurrent(low, lowToken) && !tracker.isCurrent(high, highToken),
                "unload stales in-flight tokens for the column");

        long otherToken = tracker.generationOf(other);
        check(!tracker.onDimensionChange("overworld"), "same dimension is a no-op");
        check(tracker.onDimensionChange("nether"), "dimension change applies");
        check(tracker.dirtyCount() == 0, "dimension change clears dirty set");
        check(!tracker.isCurrent(other, otherToken),
                "dimension change stales old tokens");
        // Re-dirtying the same number of times must not revive an old token.
        tracker.markSectionDirty(other);
        check(!tracker.isCurrent(other, otherToken),
                "old-dimension token never revives in new dimension");
    }

    // ---- HandoffQueue ----

    private static BakeOutcome outcome(int x) {
        return new BakeOutcome.Cancelled(new SectionRef(x, 0, 0));
    }

    private static void handoffBudgetAndStaleDrop() {
        InvalidationTracker tracker = new InvalidationTracker("overworld");
        HandoffQueue handoff = new HandoffQueue(tracker);
        SectionAddress a = new SectionAddress(0, 0, 0);
        SectionAddress b = new SectionAddress(1, 0, 0);
        long staleToken = tracker.generationOf(a);
        tracker.markSectionDirty(a); // a's bake is now stale
        long freshToken = tracker.generationOf(b);

        handoff.offer(outcome(0), staleToken);
        handoff.offer(outcome(1), freshToken);
        handoff.offer(outcome(2), HandoffQueue.UNCHECKED_GENERATION);
        handoff.offer(outcome(3), HandoffQueue.UNCHECKED_GENERATION);

        List<Integer> delivered = new ArrayList<>();
        HandoffQueue.FrameResult first = handoff.pollFrame(2,
                o -> delivered.add(o.section().x()));
        check(first.delivered() == 1 && first.staleDropped() == 1
                        && first.remaining() == 2 && first.budgetExhausted(),
                "budget counts examined incl. stale: " + first);
        check(delivered.equals(List.of(1)), "stale outcome dropped, fresh delivered FIFO");

        HandoffQueue.FrameResult second = handoff.pollFrame(10,
                o -> delivered.add(o.section().x()));
        check(second.delivered() == 2 && second.remaining() == 0
                        && !second.budgetExhausted()
                        && delivered.equals(List.of(1, 2, 3)),
                "next frame drains the rest in order: " + delivered);
        check(handoff.staleDroppedTotal() == 1 && handoff.deliveredTotal() == 3,
                "handoff totals recorded");
    }

    private static void handoffBoundedAndTimeBudget() {
        HandoffQueue bounded = new HandoffQueue(2, null);
        check(bounded.offer(outcome(0), HandoffQueue.UNCHECKED_GENERATION)
                        && bounded.offer(outcome(1), HandoffQueue.UNCHECKED_GENERATION)
                        && !bounded.offer(outcome(2), HandoffQueue.UNCHECKED_GENERATION)
                        && bounded.rejectedFullCount() == 1,
                "full queue rejects without blocking, counted");
        check(bounded.clear() == 2 && bounded.size() == 0, "clear drops backlog");

        // Fake clock: each handled outcome "takes" 100ns; budget 250ns
        // allows entries checked at t=0,100,200 and stops before t=300.
        AtomicLong nanos = new AtomicLong(0L);
        HandoffQueue timed = new HandoffQueue(16, null, nanos::get);
        for (int i = 0; i < 6; i++) {
            timed.offer(outcome(i), HandoffQueue.UNCHECKED_GENERATION);
        }
        HandoffQueue.FrameResult result = timed.pollFrame(10, 250L,
                o -> nanos.addAndGet(100L));
        check(result.delivered() == 3 && result.remaining() == 3
                        && result.budgetExhausted(),
                "time budget stops drain mid-backlog: " + result);
        HandoffQueue.FrameResult zero = timed.pollFrame(0, o -> { });
        check(zero.delivered() == 0 && zero.remaining() == 3 && zero.budgetExhausted(),
                "zero count budget delivers nothing");
    }
}
