package com.arzh.vexor.culling;

/**
 * Opt-in entity render-distance cap, scaled by entity size so large
 * entities stay visible further. baseCapBlocks <= 0 means off (vanilla).
 * Scale: cap = base * clamp(diagonal, 0.5, 8) / 2, clamped to
 * 16..512 blocks (1..32 sections, the vanilla render-distance span).
 * A 2-block-diagonal entity (roughly player-sized) gets exactly base.
 */
public record RenderDistancePolicy(double baseCapBlocks) {
    public boolean enabled() { return baseCapBlocks > 0; }
    public double capFor(BoundsBox bounds) {
        if (!enabled()) return Double.POSITIVE_INFINITY;
        double scale = Math.max(0.5, Math.min(8.0, bounds.diagonal())) / 2.0;
        return Math.max(16.0, Math.min(512.0, baseCapBlocks * scale));
    }
}
