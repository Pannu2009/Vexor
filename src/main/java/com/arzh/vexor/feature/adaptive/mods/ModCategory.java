/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

/** Coarse, loader-agnostic category used only to estimate performance impact. */
public enum ModCategory {
    RENDERING, WORLDGEN, ENTITY, TICK, CONTENT, NETWORK, UI, AUDIO, LIBRARY, UNKNOWN
}
