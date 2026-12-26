package com.arzh.vexor.client.render.host.terrain;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * XOR fence: mods that also own terrain/entity rendering. If any is
 * loaded, VEXOR never claims terrain ownership — exactly one terrain
 * renderer at a time, and the other one wins by standing still.
 *
 * <p>The id list mirrors {@code VexorClientEntry.OTHER_RENDERER_MOD_IDS}
 * in the tree (majium, sodium, embeddium, iris, entityculling,
 * chloride). {@code RendererOwnership} only models VANILLA/VEXOR/MAJIUM,
 * so the platform supplies this check as the ownership supplier and the
 * coordinator re-checks it every frame: a renderer appearing mid-session
 * (or a dependency check bypassed at load) still stands VEXOR down.
 *
 * <p>Presence is mod-list presence, not proof the other renderer is
 * actively drawing. That is the conservative direction: standing down
 * unnecessarily costs performance, double-drawing terrain costs
 * correctness.
 */
public final class OtherRenderers {

    public static final String[] MOD_IDS = {
            "majium", "sodium", "embeddium", "iris", "entityculling", "chloride"
    };

    private OtherRenderers() {
    }

    /** First loaded other-renderer mod id, if any. */
    public static Optional<String> firstPresent(Predicate<String> isLoaded) {
        for (String modId : MOD_IDS) {
            try {
                if (isLoaded.test(modId)) {
                    return Optional.of(modId);
                }
            } catch (RuntimeException checkFailure) {
                // A broken mod-list check must not read as "all clear"
                // for draw purposes; treat it as present (fail-open to
                // vanilla/other, never to double-draw).
                return Optional.of(modId + " (check failed)");
            }
        }
        return Optional.empty();
    }

    public static boolean anyPresent(Predicate<String> isLoaded) {
        return firstPresent(isLoaded).isPresent();
    }
}
