package com.arzh.vexor.client.render.core;

/**
 * Derived renderer view of the one config schema
 * ({@code host.settings.UnifiedSettings}), kept for renderer consumers
 * that read plain fields. This class is NOT a second settings model:
 * nothing persists it, the screen never edits it, and the host refreshes
 * it from the schema ({@code UnifiedSettings.applyTo}). Edit the schema.
 *
 * <p>Defaults chosen for a mid-range machine: render distance 12 sections
 * (192 blocks, inside vanilla's usual 2..32 chunk range), sight budget
 * sized to cover a 12-section radius sphere (~7,200 sections) with headroom.
 *
 * <p>The {@link QualityPreset} enum nested here is the ONE preset enum in
 * the tree (Fastest / Balanced / Best Video); the duplicate screen enum
 * from the unified overlay was skipped at merge and must not return.
 */
public final class VexorSettings {

    /** Presets named in the behaviour spec. */
    public enum QualityPreset {
        FASTEST("vexor.screen.preset.fastest"),
        BALANCED("vexor.screen.preset.balanced"),
        BEST_VIDEO("vexor.screen.preset.best_video");
        private final String labelKey;
        QualityPreset(String labelKey) { this.labelKey = labelKey; }
        public String labelKey() { return labelKey; }
    }

    /** Master switch; when false the caller renders vanilla (fail-open). */
    public boolean rendererEnabled = true;

    /** Section radius the sight walk may reach. Vanilla range is 2..32. */
    public int renderDistanceSections = 12;

    /** Cap on sections visited per sight walk; see sight.SightBudget. */
    public int sightVisitCap = 16384;

    /** Worker threads for baking; 0 means "derive from CPU count" in bake. */
    public int bakeThreads = 0;

    /** Show the top-right FPS/CPU/RAM overlay (spec requirement). */
    public boolean perfOverlay = false;

    /** Smooth (per-vertex) lighting vs flat. Standard term. */
    public boolean smoothLighting = true;

    /** Re-sort translucent quads when the camera moves (blend module). */
    public boolean resortTranslucent = true;

    public QualityPreset preset = QualityPreset.BALANCED;

    public static int derivedSightVisitCap(int radiusSections) {
        int r = clamp(radiusSections, 2, 32);
        double sphere = 4.0 / 3.0 * Math.PI * r * r * r;
        long wanted = (long) Math.ceil(sphere * 1.5);
        long cap = 256;
        while (cap < wanted) {
            cap <<= 1;
        }
        return (int) Math.min(cap, 262144);
    }

    /**
     * Apply a preset's renderer values. Kept consistent with the schema
     * bundle ({@code UnifiedSettings.applyPreset}) so the two can never
     * disagree: FASTEST is r=6 (reconciled in favour of the screen
     * bundle; the old r=8 here was the divergence), sight caps derived
     * from the render-distance sphere volume (4/3*pi*r^3 sections, 1.5x
     * headroom, power of two): r=6 -> cap 2,048; r=12 -> 16,384;
     * r=20 -> 65,536. Prefer applying presets on the schema, which also
     * sets the screen-visible fields this view does not carry.
     */
    public void applyPreset(QualityPreset p) {
        if (p == null) p = QualityPreset.BALANCED;
        this.preset = p;
        switch (p) {
            case FASTEST -> {
                renderDistanceSections = 6;
                sightVisitCap = 2048;
                smoothLighting = false;
                resortTranslucent = false;
            }
            case BALANCED -> {
                renderDistanceSections = 12;
                sightVisitCap = 16384;
                smoothLighting = true;
                resortTranslucent = true;
            }
            case BEST_VIDEO -> {
                renderDistanceSections = 20;
                sightVisitCap = 65536;
                smoothLighting = true;
                resortTranslucent = true;
            }
        }
    }

    /** Clamp fields into sane ranges after loading from disk. */
    public void sanitise() {
        renderDistanceSections = clamp(renderDistanceSections, 2, 32);
        sightVisitCap = clamp(sightVisitCap, 256, 262144);
        bakeThreads = clamp(bakeThreads, 0, 64);
        if (preset == null) preset = QualityPreset.BALANCED;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
