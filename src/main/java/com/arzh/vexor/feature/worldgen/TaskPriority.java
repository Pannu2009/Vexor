/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.worldgen;

/** Base priority of a worldgen task. Ordinal order is the priority order. */
public enum TaskPriority {
    LOW,
    NORMAL,
    HIGH,
    URGENT
}
