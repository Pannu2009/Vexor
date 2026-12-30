package com.arzh.vexor.chronicx.sink;
/**
 * Optional state-readback slice of GL, kept separate from Phase 2 Gl so
 * that interface stays frozen. When the driver object implements this,
 * the sink snapshots and restores the caller's state around a layer draw;
 * without it the sink can only unbind and reset to documented defaults.
 * Constant values are the OpenGL specification's assigned numbers.
 */
public interface GlStateQuery {
    int CURRENT_PROGRAM=0x8B8D, VERTEX_ARRAY_BINDING=0x85B5;
    int ACTIVE_TEXTURE=0x84E0, TEXTURE_BINDING_2D=0x8069;
    int DEPTH_FUNC=0x0B74, DEPTH_WRITEMASK=0x0B72;
    int BLEND_SRC_RGB=0x80C9, BLEND_DST_RGB=0x80C8, CULL_FACE_MODE=0x0B45;
    int getInteger(int pname);
    boolean isEnabled(int cap);
}
