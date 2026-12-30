package com.arzh.vexor.chronicx.meshing;

/**
 * Which render pass a quad belongs to. Opaque and translucent quads are
 * kept in separate lists so the renderer can draw opaque geometry first
 * (writing depth) and translucent geometry afterwards (blending, usually
 * back-to-front).
 */
public enum RenderLayer {
    OPAQUE,
    TRANSLUCENT;

    /** The layer for a voxel kind, or {@code null} for air (no quads). */
    public static RenderLayer of(VoxelType type) {
        switch (type) {
            case OPAQUE:
                return OPAQUE;
            case TRANSLUCENT:
                return TRANSLUCENT;
            case AIR:
            default:
                return null;
        }
    }
}
