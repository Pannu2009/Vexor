package com.arzh.vexor.client.render.core;

/**
 * How a quad's surface interacts with the depth/blend pipeline.
 * Names are standard rendering terms.
 */
public enum SurfaceKind {
    /** Fully opaque: depth write on, no blending, drawn first. */
    OPAQUE,
    /** Alpha-tested: fragments below the cutout threshold are discarded. */
    CUTOUT,
    /** Alpha-blended: must be depth-sorted far-to-near (blend module). */
    TRANSLUCENT
}
