package com.arzh.vexor.world;

import java.util.Objects;

/**
 * Fail-open composition: gate + memoised path in front of direct
 * evaluation. Contract:
 *
 * <ul>
 *   <li>Gate off → direct evaluation, memo untouched.</li>
 *   <li>Gate on → memoised evaluation; the value is bit-identical to
 *       direct evaluation either way.</li>
 *   <li>Any exception from the optimised path → counted, gate tripped
 *       (unless disabled), direct evaluation returned. This class never
 *       throws because of the optimisation layer; if direct evaluation
 *       itself throws, that propagates — it is the caller's own field.</li>
 * </ul>
 */
public final class GuardedField implements SampleSource {

    private final SampleSource direct;
    private final NoiseMemo memo;
    private final FieldGate gate;
    private final FieldCounters counters;
    private final boolean tripOnFailure;

    public GuardedField(SampleSource direct, int memoSlots,
                        FieldGate gate, FieldCounters counters,
                        boolean tripOnFailure) {
        this.direct = Objects.requireNonNull(direct, "direct");
        this.gate = Objects.requireNonNull(gate, "gate");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.memo = new NoiseMemo(direct, memoSlots, counters);
        this.tripOnFailure = tripOnFailure;
    }

    /** Default memo size, trips the gate on first optimised-path failure. */
    public GuardedField(SampleSource direct, FieldGate gate, FieldCounters counters) {
        this(direct, NoiseMemo.DEFAULT_SLOTS, gate, counters, true);
    }

    @Override
    public double sample(double x, double y, double z) {
        counters.countQuery();
        if (!gate.isEnabled()) {
            return direct.sample(x, y, z);
        }
        try {
            return memo.sample(x, y, z);
        } catch (RuntimeException failure) {
            counters.countFailure();
            counters.countFallback();
            if (tripOnFailure) {
                gate.trip();
            }
            return direct.sample(x, y, z);
        }
    }

    public NoiseMemo memo() {
        return memo;
    }

    public FieldGate gate() {
        return gate;
    }

    public FieldCounters counters() {
        return counters;
    }
}
