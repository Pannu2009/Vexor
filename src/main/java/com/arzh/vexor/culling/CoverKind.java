package com.arzh.vexor.culling;

/** How a neighbour block covers the shared face, by material behaviour. */
public enum CoverKind {
    /** Fully opaque material (stone-like). */
    OPAQUE,
    /** See-through material (glass/leaves-like); hides only identical neighbours. */
    TRANSLUCENT,
    /** No block / air: covers nothing. */
    EMPTY,
    /** Producer could not determine coverage: fail-open, never culls. */
    UNKNOWN
}
