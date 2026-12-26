package com.arzh.vexor.client.render.extras;

/**
 * Extra client options. Defaults preserve vanilla-like behaviour:
 * the master gate is OFF until the user opts in, every throttle
 * defaults to its vanilla value, and presets never enable any of
 * this. (Previously extrasEnabled defaulted true while the class
 * comment claimed opt-in; the policies were inert only because the
 * individual defaults happened to be vanilla.)
 *
 * <p>Not yet wired: no persistence, no settings-screen rows, and no
 * construction site in the client entry. See lanes/lane17 REPORT.md
 * for the one-schema recommendation that folds this into
 * UnifiedSettings instead of leaving it orphaned.
 */
public final class ClientExtrasSettings {
    /** Master gate for extras policies; opt-in, default off. */
    public boolean extrasEnabled = false;
    /** Entity occlusion culling gate (arbiter also fail-opens). */
    public boolean entityOcclusionCulling = true;
    /** Entity render-distance base cap in blocks; 0 = off (default). */
    public double entityDistanceCapBlocks = 0;
    /** Particle admission cap per frame; 0 = unlimited (default). */
    public int particleCapPerFrame = 0;
    /** Particle density percent 0..100; 100 = vanilla (default). */
    public int particleDensityPercent = 100;
    /** Max concurrent toasts; 0 = unlimited (default). */
    public int toastConcurrencyCap = 0;
    /** Coalesce duplicate toasts within this window; 0 = off. */
    public long toastCoalesceMillis = 0;
    /** Weather density: 0=FULL(vanilla) 1=HALF 2=QUARTER. */
    public int weatherDensityLevel = 0;
    /** Keep spawn chunks loaded; true = vanilla (default). Opt-in off. */
    public boolean keepSpawnChunksLoaded = true;

    public void sanitise() {
        if (Double.isNaN(entityDistanceCapBlocks)) {
            entityDistanceCapBlocks = 0;
        }
        entityDistanceCapBlocks = clamp(entityDistanceCapBlocks, 0, 512);
        particleCapPerFrame = clamp(particleCapPerFrame, 0, 100000);
        if (particleCapPerFrame > 0 && particleCapPerFrame < 100)
            particleCapPerFrame = 100;
        particleDensityPercent = clamp(particleDensityPercent, 0, 100);
        toastConcurrencyCap = clamp(toastConcurrencyCap, 0, 64);
        toastCoalesceMillis = clamp(toastCoalesceMillis, 0, 60000);
        weatherDensityLevel = clamp(weatherDensityLevel, 0, 2);
    }
    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
    private static long clamp(long v, long lo, long hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
