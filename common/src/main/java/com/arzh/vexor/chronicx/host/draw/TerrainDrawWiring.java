package com.arzh.vexor.chronicx.host.draw;

import com.arzh.vexor.chronicx.host.core.HostConfig;
import com.arzh.vexor.chronicx.host.core.HostDiagnostics;
import com.arzh.vexor.chronicx.host.core.HostMode;
import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.host.core.SuppressionPolicy;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.sink.SectionMesh;

/**
 * Per-frame draw wiring between the host and a {@link TerrainDrawSink}
 * (Lane B, own code, 2026-12-28): the one place that decides, each frame,
 * whether ChronicX may draw terrain instead of vanilla.
 *
 * <p>Shape of a frame:
 * <ol>
 *   <li>Host calls {@link #beginFrame} once, before any terrain layer draw,
 *       with the current config, visible-section coverage, and conflict /
 *       level flags. The wiring feeds {@code sink.ready()} into
 *       {@link SuppressionPolicy} and remembers the verdict.</li>
 *   <li>For each vanilla terrain layer draw, the host asks
 *       {@link #drawLayer}. Only a {@code SUPPRESS_AND_DRAW} verdict lets
 *       the call reach the sink; in every other verdict (OFF, OBSERVE,
 *       any fallback) this returns false without touching the sink, so
 *       vanilla draws exactly as it would without ChronicX.</li>
 *   <li>A false return always means "vanilla draws this layer". A true
 *       return means ChronicX drew it and vanilla must skip it. The two
 *       are per-layer: if an early layer drew and a later one fails, the
 *       host redraws only the failed layer with vanilla, and the wiring
 *       forces re-stabilisation so the next frame starts from vanilla.</li>
 * </ol>
 *
 * <p>Observe mode is therefore safe by construction: the sink may be
 * initialised and warmed with uploads for parity checks, but no draw call
 * reaches it and vanilla is never suppressed. Uploads are forwarded in
 * OBSERVE and SUPPRESS (warm-up makes the eventual transition possible)
 * and refused in OFF, where ChronicX is meant to be idle.
 *
 * <p>Render thread only; not thread-safe.
 */
public final class TerrainDrawWiring {

    private final TerrainDrawSink sink;
    private final SuppressionPolicy policy;
    private final HostDiagnostics diagnostics; // may be null

    private HostConfig lastConfig = HostConfig.defaults();
    private SuppressionPolicy.Verdict verdict;
    private boolean frameDrawFailed;
    private long frameIndex;

    public TerrainDrawWiring(TerrainDrawSink sink) {
        this(sink, new SuppressionPolicy(), null);
    }

    public TerrainDrawWiring(TerrainDrawSink sink, SuppressionPolicy policy,
                             HostDiagnostics diagnostics) {
        if (sink == null || policy == null) {
            throw new IllegalArgumentException("sink and policy are required");
        }
        this.sink = sink;
        this.policy = policy;
        this.diagnostics = diagnostics;
    }

    public TerrainDrawSink sink() {
        return sink;
    }

    /** Initialise the sink (GL context must be current). See sink contract. */
    public boolean init() {
        return sink.init();
    }

    /** Whether the sink could draw right now; feeds the policy gate. */
    public boolean ready() {
        return sink.ready();
    }

    /**
     * Evaluate this frame's suppression verdict. Call once per frame,
     * before the first terrain layer draw.
     *
     * @param config           validated host config (null = observe defaults)
     * @param coverage         ready-or-empty fraction of visible sections, 0..1
     * @param rendererConflict another terrain/shader renderer is active
     * @param levelPresent     a client level is loaded
     * @return the verdict; {@code suppressVanilla()} is the only state in
     *         which {@link #drawLayer} will draw
     */
    public SuppressionPolicy.Verdict beginFrame(HostConfig config, double coverage,
                                                boolean rendererConflict,
                                                boolean levelPresent) {
        lastConfig = config != null ? config : HostConfig.defaults();
        frameDrawFailed = false;
        frameIndex++;
        verdict = policy.evaluate(lastConfig, coverage, sink.ready(),
                rendererConflict, levelPresent);
        if (diagnostics != null) {
            switch (verdict.decision()) {
                case OBSERVE_ONLY, VANILLA_IDLE -> diagnostics.framesObserved++;
                case SUPPRESS_AND_DRAW -> diagnostics.framesSuppressed++;
                case FALLBACK_TO_VANILLA -> diagnostics.framesFellBack++;
            }
        }
        return verdict;
    }

    /** The current frame's verdict, or null before the first beginFrame. */
    public SuppressionPolicy.Verdict verdict() {
        return verdict;
    }

    public long frameIndex() {
        return frameIndex;
    }

    /**
     * Draw one layer if this frame's verdict allows suppression.
     *
     * @return true if ChronicX drew the layer (host cancels vanilla for
     *         this layer), false if vanilla must draw it — including every
     *         observe/off/fallback frame and any sink failure
     */
    public boolean drawLayer(TerrainLayer layer, DrawFrame frame) {
        if (layer == null) {
            // Unmapped (e.g. modded) render type: never suppressed.
            if (diagnostics != null) {
                diagnostics.unknownLayerDrawsKeptVanilla++;
            }
            return false;
        }
        if (verdict == null || !verdict.suppressVanilla() || frameDrawFailed) {
            return false;
        }
        boolean drew = sink.drawLayer(layer, frame);
        if (!drew) {
            // A layer failed after the frame was cleared to suppress.
            // Vanilla redraws this layer; later layers this frame also go
            // vanilla, and suppression must re-stabilise from scratch.
            frameDrawFailed = true;
            policy.reset();
            if (diagnostics != null) {
                diagnostics.framesFellBack++;
            }
        }
        return drew;
    }

    /**
     * Forward a section upload to the sink, except in OFF mode where
     * ChronicX stays idle. Allowed while observing so the arena can warm
     * up before suppression is ever requested.
     */
    public boolean uploadSection(TerrainLayer layer, SectionKey key, SectionMesh mesh) {
        if (lastConfig.mode() == HostMode.OFF) {
            return false;
        }
        return sink.uploadSection(layer, key, mesh);
    }

    public void removeSection(SectionKey key) {
        sink.removeSection(key);
    }

    /**
     * Level unload / dimension change: drop all geometry and force
     * suppression to re-stabilise before it can engage again.
     */
    public void onLevelUnload() {
        sink.releaseAll();
        policy.reset();
        verdict = null;
        frameDrawFailed = false;
    }

    /** Full teardown. The wiring can be re-initialised afterwards. */
    public void releaseAll() {
        onLevelUnload();
    }

    public String lastError() {
        return sink.lastError();
    }
}
