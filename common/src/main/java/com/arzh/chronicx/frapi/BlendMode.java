package com.arzh.chronicx.frapi;

/**
 * How a quad's texels combine with what is already drawn. These are the
 * three terrain layers of ChronicX-SPEC.md section 5.4, named in ordinary
 * domain vocabulary.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own enum from the spec. A future adapter maps the public
 * Fabric Renderer API blend concepts onto these values (see SPEC.md);
 * no Fabric API code is reproduced here.
 */
public enum BlendMode {
    /** Fully opaque texels; depth write on, blending off. Drawn first. */
    DEFAULT,
    /** Alpha-tested texels (leaves, plants); discard below the threshold. */
    CUTOUT,
    /** Blended texels (water, glass, ice); drawn back-to-front, last. */
    TRANSLUCENT;

    public boolean isTranslucent() {
        return this == TRANSLUCENT;
    }

    /** Draw order among terrain layers: lower draws earlier. */
    public int drawOrder() {
        switch (this) {
            case DEFAULT: return 0;
            case CUTOUT: return 1;
            case TRANSLUCENT: return 2;
            default: throw new IllegalStateException("unhandled " + this);
        }
    }
}
