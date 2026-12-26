package com.arzh.vexor.client.render.extras;

import com.arzh.vexor.client.render.host.settings.UnifiedSettings;

import java.util.Objects;

/**
 * Maps the settings-screen schema ({@link UnifiedSettings}) onto
 * {@link ClientExtrasSettings} for the fields the screen already owns.
 *
 * <p>Deliberately narrow: only entity occlusion and particle density
 * are bridged, because those are the extras with screen options today.
 * The opt-in throttles (distance cap, particle hard cap, toast cap and
 * coalesce window, weather density level, spawn-chunk toggle) are NOT
 * touched here, so applying a quality preset can never switch them on
 * behind the user's back; they change only through their own options
 * once those exist in the catalog.
 */
public final class ExtrasSettingsBridge {

    private ExtrasSettingsBridge() {
    }

    public static void apply(UnifiedSettings screen, ClientExtrasSettings extras) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(extras, "extras");
        extras.entityOcclusionCulling = screen.occlusionCulling;
        extras.particleDensityPercent = switch (screen.particles) {
            case ALL -> 100;
            case REDUCED -> 50;
            case MINIMAL -> 15;
        };
        // Weather on/off stays a vanilla/screen concern; the density
        // level is an independent opt-in and is left as the user set it.
        extras.sanitise();
    }
}
