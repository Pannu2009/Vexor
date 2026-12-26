package com.arzh.vexor.tick;

/**
 * Lane 10: the two independent opt-in switches mapped onto gate
 * settings. The switches are HostConfig's existing
 * {@code throttle.entity_ticks} and
 * {@code throttle.skip_distant_entity_render} (both default false, both
 * outside the preset catalog); the platform layer passes those two
 * booleans in, so this class stays free of config/render types.
 *
 * <p>Radii, hurt window and budget keep the {@link SkipSettings}
 * defaults until a real config surface for them exists. Inventing
 * config keys here would create a second schema; that is a parent-lane
 * decision, recorded in the lane report.
 */
public final class SkipGateSettings {

    private SkipGateSettings() {
    }

    /** Tick-gate settings; disabled unless the tick switch is on. */
    public static SkipSettings forTickSwitch(boolean throttleEntityTicks) {
        return SkipSettings.disabledByDefault()
                .withEnabled(throttleEntityTicks);
    }

    /** Render-gate settings; disabled unless the render switch is on. */
    public static SkipSettings forRenderSwitch(
            boolean skipDistantEntityRender) {
        return SkipSettings.disabledByDefault()
                .withEnabled(skipDistantEntityRender);
    }

    /** Fresh tick gate from the tick switch (new counters each reload). */
    public static EntitySkipGate tickGate(boolean throttleEntityTicks) {
        return new EntitySkipGate(EntitySkipGate.Mode.TICK,
                forTickSwitch(throttleEntityTicks));
    }

    /** Fresh render gate from the render switch. */
    public static EntitySkipGate renderGate(boolean skipDistantEntityRender) {
        return new EntitySkipGate(EntitySkipGate.Mode.RENDER,
                forRenderSwitch(skipDistantEntityRender));
    }
}
