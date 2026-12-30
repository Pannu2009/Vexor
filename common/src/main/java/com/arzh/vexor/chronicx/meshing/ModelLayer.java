/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.3, 5.4.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

/**
 * Render pass for model/fluid geometry. Phase 1 only separated opaque from
 * translucent; baked models also need cutout (alpha-tested: leaves, plants),
 * which is drawn with the opaque pass state but discards low-alpha texels.
 */
public enum ModelLayer {
    OPAQUE,
    CUTOUT,
    TRANSLUCENT
}
