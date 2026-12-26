package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.screen.PerfSampler;

import java.util.Objects;
import java.util.Optional;

/**
 * Perf-overlay wiring logic: who samples, and when a reading may be shown.
 * The overlay toggle comes from the one config system
 * ({@code perf_overlay} catalog option, mirrored into VexorSettings).
 * Sampling only happens while enabled, so a disabled overlay costs one
 * boolean check per frame. Rendering the box stays in screen/PerfOverlay.
 */
public final class OverlayGate {

    private final HostConfig config;
    private final PerfSampler sampler;

    public OverlayGate(HostConfig config, PerfSampler sampler) {
        this.config = Objects.requireNonNull(config, "config");
        this.sampler = Objects.requireNonNull(sampler, "sampler");
    }

    public boolean enabled() {
        return config.renderer().perfOverlay;
    }

    /**
     * Call once per rendered frame. Returns the reading to draw top-right
     * (FPS current/average/min, CPU %, RAM used/max) when enabled, empty
     * when disabled. Never throws into the frame loop.
     */
    public Optional<PerfSampler.Reading> onFrame() {
        if (!enabled()) {
            return Optional.empty();
        }
        try {
            sampler.onFrame();
            return Optional.of(sampler.reading());
        } catch (RuntimeException samplerFailure) {
            // Overlay is diagnostics; it must never take a frame down.
            return Optional.empty();
        }
    }
}
