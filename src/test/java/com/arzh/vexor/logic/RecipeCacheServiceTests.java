package com.arzh.vexor.logic;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/** Pure-Java harness for RecipeCacheService. Run via tools/run-pure-tests.sh
 *  after copying into src/test (it discovers main-method harnesses). */
public final class RecipeCacheServiceTests {
    static int checks;
    static void ok(boolean c, String m) { checks++; if (!c) throw new AssertionError(m); }
    static RecipeIndex.RecipeSignature sig(int... ids) {
        int[] counts = new int[ids.length];
        java.util.Arrays.fill(counts, 1);
        return new RecipeIndex.RecipeSignature(ids, counts);
    }

    public static void main(String[] args) {
        AtomicInteger calls = new AtomicInteger();
        RecipeCacheService<String> svc = new RecipeCacheService<>(4, true);

        // Miss then hit; direct runs once.
        ok(svc.lookup(sig(1, 2), null,
                () -> { calls.incrementAndGet(); return Optional.of("r"); })
                .equals(Optional.of("r")), "first lookup");
        ok(svc.lookup(sig(1, 2), null,
                () -> { calls.incrementAndGet(); return Optional.of("x"); })
                .equals(Optional.of("r")), "hit returns cached");
        ok(calls.get() == 1, "direct once");
        var snap = svc.snapshot();
        ok(snap.lookups() == 2 && snap.misses() == 1 && snap.hits() == 1, "counters hit/miss");

        // Negative result cached.
        svc.lookup(sig(9), null, () -> { calls.incrementAndGet(); return Optional.empty(); });
        svc.lookup(sig(9), null, () -> { calls.incrementAndGet(); return Optional.of("late"); });
        ok(svc.snapshot().negativeHits() == 1 && calls.get() == 2, "negative cached");

        // Invalidation forces re-lookup; source counted.
        svc.invalidate(RecipeCacheService.Invalidation.DATAPACK_RELOAD);
        ok(svc.lookup(sig(1, 2), null,
                () -> { calls.incrementAndGet(); return Optional.of("r2"); })
                .equals(Optional.of("r2")), "post-reload fresh answer");
        ok(svc.invalidations(RecipeCacheService.Invalidation.DATAPACK_RELOAD) == 1
                && svc.snapshot().invalidations() == 1, "invalidation counted");
        ok(svc.snapshot().generation() == 1, "generation bumped");

        // Gate off: always direct, counted, cache untouched.
        svc.setEnabled(false);
        int before = calls.get();
        svc.lookup(sig(1, 2), null, () -> { calls.incrementAndGet(); return Optional.of("d"); });
        svc.lookup(sig(1, 2), null, () -> { calls.incrementAndGet(); return Optional.of("d"); });
        ok(calls.get() == before + 2 && svc.snapshot().bypassGateOff() == 2, "gate off bypass");
        svc.setEnabled(true);
        ok(svc.lookup(sig(1, 2), null,
                () -> { calls.incrementAndGet(); return Optional.of("no"); })
                .equals(Optional.of("r2")), "gate back on, entry still valid");

        // Unsignable / type-not-allowed bypass reasons.
        svc.lookup(null, RecipeCacheService.Bypass.UNSIGNABLE_INPUT, () -> Optional.of("u"));
        svc.lookup(null, RecipeCacheService.Bypass.TYPE_NOT_ALLOWED, () -> Optional.of("t"));
        snap = svc.snapshot();
        ok(snap.bypassUnsignable() == 1 && snap.bypassTypeNotAllowed() == 1, "bypass reasons");

        // Signature builder throwing fails open to direct, counted.
        ok(svc.lookupSigning(() -> { throw new IllegalStateException("sign boom"); },
                RecipeCacheService.Bypass.UNSIGNABLE_INPUT, () -> Optional.of("direct"))
                .equals(Optional.of("direct")), "signing failure fail-open");
        ok(svc.snapshot().bypassCacheFailure() == 1, "cache failure counted");

        // Null signature from builder = declared bypass, not a failure.
        svc.lookupSigning(() -> null, RecipeCacheService.Bypass.UNSIGNABLE_INPUT,
                () -> Optional.empty());
        ok(svc.snapshot().bypassUnsignable() == 2, "null signature bypass");

        // Direct lookup throwing propagates, is not retried, not cached.
        AtomicInteger boomCalls = new AtomicInteger();
        boolean threw = false;
        try {
            svc.lookup(sig(7), null, () -> {
                boomCalls.incrementAndGet();
                throw new IllegalArgumentException("vanilla boom");
            });
        } catch (IllegalArgumentException e) { threw = true; }
        ok(threw && boomCalls.get() == 1, "direct failure propagates once");
        ok(svc.snapshot().directFailures() == 1, "direct failure counted");
        ok(svc.lookup(sig(7), null, () -> Optional.of("recovered"))
                .equals(Optional.of("recovered")), "failure not cached");

        // Gate counters agree in shape.
        var gate = svc.gateCounters();
        ok(gate.allowed() > 0 && gate.skipped() > 0 && gate.errors() >= 2, "gate counters");

        System.out.println("RecipeCacheServiceTests: " + checks + " checks passed");
    }
}
