package com.arzh.vexor.world;

import java.util.Objects;

/**
 * EXPERIMENTAL, DEFAULT OFF: substitution of VEXOR's own noise field
 * ({@link GradientField} / {@link OctaveStack}) for the host sampler.
 *
 * <p><b>This is not an optimisation and it is not value-identical.</b>
 * The own field is a different noise function from the host's: same
 * coordinates in, different values out. Routing worldgen through it
 * changes generated terrain/features and breaks seed compatibility
 * with the host. It exists only so that behaviour can be experimented
 * with deliberately, behind a gate that:
 *
 * <ul>
 *   <li>starts <b>off</b> and is never enabled by construction,
 *       presets, or the safe memoisation path;</li>
 *   <li>can only be switched on through a method whose name states
 *       that values will differ, so no call site can enable it by
 *       accident or by copying a generic "enable optimisation" line;</li>
 *   <li>trips itself off on the first failure, after which
 *       {@link NoiseWiring} fails open to the host sampler;</li>
 *   <li>never reads or writes the host memo table, so experimental
 *       values can never be served later as if they were host values.</li>
 * </ul>
 *
 * <p>Any settings UI or config key bound to this gate must carry the
 * {@link #LABEL} wording (or clearer), never a plain performance label.
 */
public final class OwnFieldExperiment {

    /** Mandatory label for any UI/config/log surface exposing this gate. */
    public static final String LABEL =
            "EXPERIMENTAL own noise field (default off): values differ from "
                    + "the host sampler - worldgen output and seed compatibility change";

    private final SampleSource ownField;
    private final NoiseWiringCounters counters;
    private volatile boolean enabled;

    public OwnFieldExperiment(SampleSource ownField, NoiseWiringCounters counters) {
        this.ownField = Objects.requireNonNull(ownField, "ownField");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.enabled = false;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * The only way on. The name is the warning: enabling this changes
     * the values worldgen sees. Callers must surface {@link #LABEL}
     * wherever the enabling decision is presented.
     */
    public void enableAfterAcknowledgingValuesDiffer() {
        enabled = true;
    }

    public void disable() {
        enabled = false;
    }

    /** Trips the gate off after a failure. Idempotent; re-enabling is
     *  again an explicit, labelled decision. */
    void trip() {
        enabled = false;
    }

    /**
     * Samples the own field. Only {@link NoiseWiring} should call this,
     * and only while enabled.
     *
     * @throws IllegalStateException if called while disabled, so an
     *         accidental direct call fails loudly instead of silently
     *         substituting values
     */
    public double sample(double x, double y, double z) {
        if (!enabled) {
            throw new IllegalStateException(
                    "own-field experiment is disabled; refusing to substitute values");
        }
        counters.countExperimentalSample();
        return ownField.sample(x, y, z);
    }
}
