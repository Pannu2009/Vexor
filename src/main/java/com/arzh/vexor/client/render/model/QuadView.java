package com.arzh.vexor.client.render.model;

/**
 * Read-only access to one quad's data.
 *
 * <p>Consumers (bake, blend, draw preparation) depend on this interface so
 * they never care how a quad was produced. Corner indices run 0..3 in
 * winding order as emitted; this API does not reorder corners.
 *
 * <p>Positions are block-local: a unit cube spans 0..1 per axis. A view
 * never carries a section or world origin.
 */
public interface QuadView {

    int CORNERS = 4;

    /** Block-local X of the given corner. */
    float x(int corner);

    /** Block-local Y of the given corner. */
    float y(int corner);

    /** Block-local Z of the given corner. */
    float z(int corner);

    /** Texture U of the given corner, nominally 0..1 across the sprite. */
    float u(int corner);

    /** Texture V of the given corner, nominally 0..1 across the sprite. */
    float v(int corner);

    /** Packed ARGB colour of the given corner. */
    int argb(int corner);

    /**
     * Packed light of the given corner: block light in the low byte,
     * sky light in the next byte, each 0..15 (Minecraft's light range).
     * Upper bytes are zero.
     */
    int light(int corner);

    /** Face normal X component, unit length. */
    float normalX();

    /** Face normal Y component, unit length. */
    float normalY();

    /** Face normal Z component, unit length. */
    float normalZ();

    /** How this quad's surface should be treated. */
    SurfacePaint paint();
}
