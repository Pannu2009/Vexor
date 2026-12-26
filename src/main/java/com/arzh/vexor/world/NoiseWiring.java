package com.arzh.vexor.world;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Wiring facade between a host worldgen sampler and this package.
 *
 * <p>Two mutually exclusive routes, kept apart on purpose:
 *
 * <ol>
 *   <li><b>Safe memoisation (value-identical).</b> The host sampler
 *       stays the source of every value; {@link HostFieldMemo} only
 *       avoids recomputing a value the host already produced for the
 *       exact same (context key, epoch, coordinate bits). Off until
 *       the adapter both requests it and attests
 *       {@link HostPurity#PURE_WITHIN_EPOCH}. Any memo-layer failure
 *       trips memoisation off and fails open to a direct host call.</li>
 *   <li><b>Own-field experiment (value-changing).</b>
 *       {@link OwnFieldExperiment}, default off, clearly labelled.
 *       Substituting VEXOR's own field changes worldgen values; it is
 *       never presented or enabled as an optimisation. While it is on,
 *       the memo table is neither read nor written, so experimental
 *       values cannot leak into the safe route.</li>
 * </ol>
 *
 * <p>Default state — fresh construction, no calls — is plain host
 * sampling: memoisation unrequested and unattested, experiment off.
 * That is the only state a preset or first run may produce.
 *
 * <p>Adapter obligations (the adapter is the only code that knows the
 * host; this class cannot check any of these):
 * <ul>
 *   <li>Fold <em>every</em> host input beyond (x, y, z) that can change
 *       the value — sampler/density-function identity, dimension, seed
 *       variant — into the per-call {@code contextKey}, or do not
 *       attest purity.</li>
 *   <li>Call {@link #advanceEpoch()} before sampling under a changed
 *       seed, world, or sampler state, and quiesce in-flight sampling
 *       across that transition; a sample that started in the old epoch
 *       may still return an old-epoch host value.</li>
 *   <li>Only attest purity for a sampler that is deterministic and
 *       side-effect-free per key within an epoch, safe to call from
 *       the threads that will call this facade, and safe to call
 *       <em>fewer</em> times than unoptimised code would (a memo hit
 *       skips the host call entirely).</li>
 * </ul>
 *
 * <p>Failure policy: optimisation-layer failures fail open to the host
 * and trip the responsible gate. A failure thrown by the host sampler
 * itself propagates unwrapped and exactly once — that is unoptimised
 * host behaviour, and retrying it would double any side effects.
 * {@link Error}s are never caught.
 */
public final class NoiseWiring implements SampleSource {

    private final SampleSource host;
    private final HostFieldMemo memo;
    private final OwnFieldExperiment experiment; // nullable: safe-only wiring
    private final NoiseWiringCounters counters;
    private final AtomicLong epoch = new AtomicLong();

    private volatile boolean memoRequested;
    private volatile HostPurity purity = HostPurity.UNVERIFIED;
    private volatile boolean memoTripped;

    /** Safe-only wiring: no own field exists to substitute. */
    public NoiseWiring(SampleSource host, int memoSlots,
                       NoiseWiringCounters counters) {
        this(host, null, memoSlots, counters);
    }

    /**
     * Wiring with an own field available behind the default-off
     * experiment gate. Passing an own field does not enable it.
     */
    public NoiseWiring(SampleSource host, SampleSource ownField, int memoSlots,
                       NoiseWiringCounters counters) {
        this.host = Objects.requireNonNull(host, "host");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.memo = new HostFieldMemo(host, memoSlots, counters);
        this.experiment = ownField == null
                ? null
                : new OwnFieldExperiment(ownField, counters);
    }

    /** Convenience: default memo size, fresh counters. */
    public NoiseWiring(SampleSource host) {
        this(host, null, HostFieldMemo.DEFAULT_SLOTS, new NoiseWiringCounters());
    }

    // ------------------------------------------------------------ routing

    /**
     * Samples for one host context. {@code contextKey} must distinguish
     * every host sampler/state whose values may differ at the same
     * coordinates (see class javadoc).
     */
    public double sample(long contextKey, double x, double y, double z) {
        counters.countQuery();

        OwnFieldExperiment exp = experiment;
        if (exp != null && exp.isEnabled()) {
            try {
                return exp.sample(x, y, z);
            } catch (RuntimeException failure) {
                counters.countExperimentalFailure();
                counters.countFailOpen();
                exp.trip();
                memo.clear();
                return hostDirect(x, y, z);
            }
        }

        if (memoRequested && !memoTripped) {
            if (purity != HostPurity.PURE_WITHIN_EPOCH) {
                // Requested but not attested: refuse, visibly. Serving
                // memo hits here could change values.
                counters.countMemoRefusedUnverified();
                return hostDirect(x, y, z);
            }
            try {
                return memo.sample(contextKey, epoch.get(), x, y, z);
            } catch (HostFieldMemo.HostSampleFailure hostFailure) {
                // The host itself failed. Propagate its failure once,
                // unwrapped; do not retry it and do not trip the memo
                // for a fault that is not the memo's.
                throw (RuntimeException) hostFailure.getCause();
            } catch (RuntimeException memoFailure) {
                counters.countMemoFailure();
                counters.countMemoTrip();
                counters.countFailOpen();
                memoTripped = true;
                return hostDirect(x, y, z);
            }
        }

        return hostDirect(x, y, z);
    }

    /**
     * Single-context convenience (context key 0). Only correct for an
     * adapter fronting exactly one host sampler state per epoch; if
     * there is any doubt, use {@link #sample(long, double, double, double)}.
     */
    @Override
    public double sample(double x, double y, double z) {
        return sample(0L, x, y, z);
    }

    private double hostDirect(double x, double y, double z) {
        counters.countHostDirect();
        try {
            return host.sample(x, y, z);
        } catch (RuntimeException hostFailure) {
            counters.countHostFailure();
            throw hostFailure;
        }
    }

    // ------------------------------------------------------- safe memo gate

    /**
     * Requests memoisation under the adapter's purity attestation.
     * With {@link HostPurity#UNVERIFIED} the request is recorded but
     * every query is refused at the memo and counted, so a wiring
     * mistake shows up in counters instead of silently changing values.
     * Re-requesting after a trip is the explicit way to re-arm.
     */
    public void requestMemoisation(HostPurity attestation) {
        this.purity = Objects.requireNonNull(attestation, "attestation");
        this.memoTripped = false;
        this.memoRequested = true;
    }

    public void disableMemoisation() {
        this.memoRequested = false;
        memo.clear();
    }

    /** True only when memo hits can actually be served right now. */
    public boolean isMemoisationActive() {
        return memoRequested && !memoTripped
                && purity == HostPurity.PURE_WITHIN_EPOCH
                && (experiment == null || !experiment.isEnabled());
    }

    public boolean isMemoTripped() {
        return memoTripped;
    }

    // ----------------------------------------------------- experiment gate

    /**
     * The experiment gate, or {@code null} for safe-only wiring.
     * Enabling it requires its own labelled method; there is
     * deliberately no boolean setter on this facade.
     */
    public OwnFieldExperiment experiment() {
        return experiment;
    }

    public boolean isExperimentEnabled() {
        return experiment != null && experiment.isEnabled();
    }

    // ------------------------------------------------------------ lifecycle

    public long epoch() {
        return epoch.get();
    }

    /**
     * Starts a new epoch: every memoised value becomes unreachable
     * (epoch is part of the key) and the table is cleared. Call before
     * sampling under a changed seed/world/sampler state.
     *
     * @return the new epoch
     */
    public long advanceEpoch() {
        long next = epoch.incrementAndGet();
        counters.countEpochAdvance();
        memo.clear();
        return next;
    }

    public NoiseWiringCounters counters() {
        return counters;
    }

    public HostFieldMemo memo() {
        return memo;
    }

    /** One-line human status for logs/overlay. The experiment state is
     *  always spelled out, including when off. */
    public String statusLine() {
        String memoPart = isMemoisationActive()
                ? "host memo ON (value-identical, attested pure)"
                : memoTripped
                        ? "host memo TRIPPED OFF (failed open to host)"
                        : "host memo off";
        String experimentPart = experiment == null
                ? "own-field experiment not wired"
                : experiment.isEnabled()
                        ? OwnFieldExperiment.LABEL + " - CURRENTLY ON"
                        : "own-field experiment OFF (default; values would differ)";
        return "noise wiring: " + memoPart + "; " + experimentPart
                + "; epoch " + epoch.get();
    }
}
