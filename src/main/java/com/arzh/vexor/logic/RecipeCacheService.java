package com.arzh.vexor.logic;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Wiring layer over {@link RecipeIndex}: gate, bypass reasons, invalidation
 * sources, counters, and fail-open behaviour. Pure Java; the Minecraft-facing
 * adapter (signature building, reload events, direct lookup) lives in the
 * platform layer and calls into this class.
 *
 * <p>Fail-open contract, precisely:
 * <ul>
 *   <li>Gate off, caller-declared bypass, or a failure while building the
 *       signature / consulting the cache: the caller's direct (vanilla)
 *       lookup runs and its result is returned. The cache never invents an
 *       answer.</li>
 *   <li>A failure <em>inside</em> the direct lookup propagates unchanged and
 *       is never retried by this layer (no double side effects) and never
 *       cached. Vanilla would have thrown too; swallowing it would change
 *       gameplay, which fail-open must not do.</li>
 * </ul>
 *
 * <p>Threading: all entry points are synchronized. {@code RecipeIndex} is
 * not thread-safe, and recipe lookups are expected on the server thread;
 * the lock also makes an off-thread caller safe instead of corrupting the
 * map. Cost: a cache miss runs the direct lookup under the lock, so misses
 * serialise. Re-entrant lookups from inside a direct lookup are fine
 * (Java monitors are re-entrant).
 *
 * <p>Own code written for VEXOR from the behaviour spec only. No
 * FastSuite/Majium code, names, or constants consulted.
 */
public final class RecipeCacheService<R> {

    /** Why a lookup did not use the cache. Counted separately. */
    public enum Bypass {
        GATE_OFF,
        /** Input the signature cannot represent soundly (e.g. component-bearing stacks). */
        UNSIGNABLE_INPUT,
        /** Recipe type not on the caller's allowlist. */
        TYPE_NOT_ALLOWED,
        /** Signature construction or cache consult threw; direct lookup used. */
        CACHE_FAILURE
    }

    /** What invalidated the cache. Counted separately. */
    public enum Invalidation {
        DATAPACK_RELOAD,
        TAGS_UPDATED,
        RECIPES_SYNCED,
        MANUAL
    }

    public record Snapshot(
            long lookups, long hits, long negativeHits, long misses,
            long evictions, long directFailures,
            long bypassGateOff, long bypassUnsignable,
            long bypassTypeNotAllowed, long bypassCacheFailure,
            long invalidations, long generation, int size, boolean enabled) {}

    private final RecipeIndex<R> index;
    private final LogicGate gate;
    private long lookups;
    private final long[] bypassCounts = new long[Bypass.values().length];
    private final long[] invalidationCounts = new long[Invalidation.values().length];

    /**
     * @param capacity  max cached signatures (LRU eviction inside the index)
     * @param initiallyEnabled gate state; identical-output argument for
     *        default-on rests on the adapter only signing inputs it can
     *        represent exactly — see platform adapter. If that argument is
     *        ever weakened, construct disabled (opt-in).
     */
    public RecipeCacheService(int capacity, boolean initiallyEnabled) {
        this.index = new RecipeIndex<>(capacity);
        this.gate = new LogicGate(initiallyEnabled);
    }

    public synchronized boolean isEnabled() { return gate.isEnabled(); }

    /** Gate off = every lookup goes direct; cached entries are kept but unused. */
    public synchronized void setEnabled(boolean enabled) { gate.setEnabled(enabled); }

    /**
     * Cached lookup. {@code signature} may be null to declare the input
     * unsignable, in which case {@code bypassReason} (not GATE_OFF /
     * CACHE_FAILURE) is counted and the direct lookup runs.
     */
    public synchronized Optional<R> lookup(
            RecipeIndex.RecipeSignature signature,
            Bypass bypassReason,
            Supplier<Optional<R>> direct) {
        Objects.requireNonNull(direct, "direct");
        lookups++;
        if (!gate.isEnabled()) {
            bypassCounts[Bypass.GATE_OFF.ordinal()]++;
            gate.counters().countSkipped();
            return direct.get();
        }
        if (signature == null) {
            Bypass reason = (bypassReason == null
                    || bypassReason == Bypass.GATE_OFF
                    || bypassReason == Bypass.CACHE_FAILURE)
                    ? Bypass.UNSIGNABLE_INPUT : bypassReason;
            bypassCounts[reason.ordinal()]++;
            gate.counters().countSkipped();
            return direct.get();
        }
        gate.counters().countAllowed();
        boolean[] directInvoked = {false};
        try {
            return index.resolveRecipe(signature, () -> {
                directInvoked[0] = true;
                return direct.get();
            });
        } catch (RuntimeException e) {
            if (directInvoked[0]) {
                // The direct (vanilla) lookup itself threw. Propagate,
                // do not retry, do not cache (index already guarantees).
                gate.counters().countError();
                throw e;
            }
            // Cache-internal failure before direct ran: fail open, once.
            bypassCounts[Bypass.CACHE_FAILURE.ordinal()]++;
            gate.counters().countError();
            return direct.get();
        }
    }

    /**
     * Signature-building form: if {@code signatureSupplier} throws or
     * returns null, the lookup bypasses to direct (fail-open) instead of
     * propagating a VEXOR-side error into gameplay.
     */
    public synchronized Optional<R> lookupSigning(
            Supplier<RecipeIndex.RecipeSignature> signatureSupplier,
            Bypass nullSignatureReason,
            Supplier<Optional<R>> direct) {
        Objects.requireNonNull(signatureSupplier, "signatureSupplier");
        if (!gate.isEnabled()) {
            return lookup(null, Bypass.GATE_OFF, direct);
        }
        RecipeIndex.RecipeSignature signature;
        try {
            signature = signatureSupplier.get();
        } catch (RuntimeException e) {
            lookups++;
            bypassCounts[Bypass.CACHE_FAILURE.ordinal()]++;
            gate.counters().countError();
            return Objects.requireNonNull(direct, "direct").get();
        }
        return lookup(signature, nullSignatureReason, direct);
    }

    /** Drop all cached results (generation bump; stale entries ignored lazily). */
    public synchronized void invalidate(Invalidation source) {
        Objects.requireNonNull(source, "source");
        invalidationCounts[source.ordinal()]++;
        index.invalidateAll();
    }

    public synchronized long invalidations(Invalidation source) {
        return invalidationCounts[source.ordinal()];
    }

    public synchronized Snapshot snapshot() {
        long totalInvalidations = 0;
        for (long n : invalidationCounts) totalInvalidations += n;
        return new Snapshot(
                lookups, index.hits(), index.negativeHits(), index.misses(),
                index.evictions(), index.failures(),
                bypassCounts[Bypass.GATE_OFF.ordinal()],
                bypassCounts[Bypass.UNSIGNABLE_INPUT.ordinal()],
                bypassCounts[Bypass.TYPE_NOT_ALLOWED.ordinal()],
                bypassCounts[Bypass.CACHE_FAILURE.ordinal()],
                totalInvalidations, index.generation(), index.size(),
                gate.isEnabled());
    }

    /** Underlying gate counters (allowed/skipped/errors) for diagnostics. */
    public LogicCounters.Snapshot gateCounters() { return gate.counters().snapshot(); }
}
