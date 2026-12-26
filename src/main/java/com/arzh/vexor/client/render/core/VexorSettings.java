package com.arzh.vexor.client.render.core;

/**
 * User-facing renderer options. Plain mutable value holder; persistence is
 * platform.SettingsStore's job, UI is screen module's job.
 *
 * <p>Defaults chosen for a mid-range machine: render distance 12 sections
 * (192 blocks, inside vanilla's usual 2..32 chunk range), sight budget
 * sized to cover a 12-section radius sphere (~7,200 sections) with headroom.
 */
public final class VexorSettings {

    /** Presets named in the behaviour spec. */
    public enum QualityPreset {
        FASTEST, BALANCED, BEST_VIDEO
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

    /**
     * Apply a preset's values. Numbers derived from the render-distance
     * sphere volume (4/3*pi*r^3 sections) so the sight cap always covers
     * the requested radius: r=8 -> ~2,145 sections, cap 4,096;
     * r=12 -> ~7,238, cap 16,384; r=20 -> ~33,510, cap 65,536.
     */
    public void applyPreset(QualityPreset p) {
        this.preset = p;
        switch (p) {
            case FASTEST -> {
                renderDistanceSections = 8;
                sightVisitCap = 4096;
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
