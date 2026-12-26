/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

/** The three player-facing presets. Display names are part of the UI contract. */
public enum Preset {
    BALANCED("Balanced"),
    FASTEST("Fastest"),
    BEST_VIDEO("BestVideo");

    private final String displayName;
    Preset(String displayName) { this.displayName = displayName; }
    public String displayName() { return displayName; }
}
