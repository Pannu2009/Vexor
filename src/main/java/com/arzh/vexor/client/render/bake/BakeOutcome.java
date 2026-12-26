package com.arzh.vexor.client.render.bake;

/**
 * Exactly one outcome is delivered per accepted bake request. Fail-open is
 * a value, not an exception crossing threads: on {@link VanillaFallback}
 * the render side draws the section with vanilla rendering and may
 * re-request a bake later.
 */
public sealed interface BakeOutcome {

    SectionRef section();

    record Meshed(SectionRef section, BakePayload payload) implements BakeOutcome {
    }

    record Cancelled(SectionRef section) implements BakeOutcome {
    }

    record VanillaFallback(SectionRef section, String reason) implements BakeOutcome {
    }
}
