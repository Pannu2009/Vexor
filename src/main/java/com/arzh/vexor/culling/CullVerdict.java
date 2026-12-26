package com.arzh.vexor.culling;

/** Face-level decision. DRAW is the fail-open default everywhere. */
public enum CullVerdict {
    DRAW,
    CULL
}
