package com.arzh.vexor.client.render.host.terrain;

import java.util.Locale;

/**
 * Lane 2 terrain wiring mode. Drop-in destination:
 * {@code src/main/java/com/arzh/vexor/client/render/host/terrain/}.
 *
 * <p>{@link #OBSERVATION} is the default and the only mode that is safe to
 * ship untested: snapshot, mesh, vault and draw planning run, but no GL
 * draw call is issued and vanilla terrain is untouched.
 *
 * <p>{@link #DRAW_ATTEMPT} additionally uploads and issues the planned
 * draws, but only when every gate in {@link TerrainCoordinator} passes
 * (ownership XOR, fail-open guard, atlas policy, GL port readiness).
 * Even then it is an <em>additive</em> draw: nothing in this lane
 * suppresses vanilla chunk rendering (that needs a mixin or an event
 * that does not exist in the verified tree), so vanilla and VEXOR
 * geometry would both be on screen. It is a bring-up tool, not a
 * takeover.
 */
public enum TerrainMode {
    OBSERVATION,
    DRAW_ATTEMPT;

    /** Forgiving parse: anything unrecognised is {@link #OBSERVATION}. */
    public static TerrainMode parse(String raw) {
        if (raw == null) {
            return OBSERVATION;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "draw-attempt", "draw_attempt", "drawattempt", "draw" -> DRAW_ATTEMPT;
            default -> OBSERVATION;
        };
    }

    public String configValue() {
        return this == DRAW_ATTEMPT ? "draw-attempt" : "observation";
    }
}
