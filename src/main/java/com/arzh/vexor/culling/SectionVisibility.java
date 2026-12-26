package com.arzh.vexor.culling;

/**
 * Chunk-section visibility as consumed by the coordinator. Produced by an
 * adapter over the sight module; UNKNOWN fails open (section draws).
 */
public enum SectionVisibility {
    VISIBLE,
    HIDDEN,
    UNKNOWN
}
