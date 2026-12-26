/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

/** Depth comparison function. */
public enum DepthFunc {
    NEVER, LESS, LEQUAL, EQUAL, GEQUAL, GREATER, ALWAYS
}
