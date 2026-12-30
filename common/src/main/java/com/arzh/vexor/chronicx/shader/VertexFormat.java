package com.arzh.vexor.chronicx.shader;

/**
 * Interleaved chunk-terrain vertex layout, designed from first principles.
 *
 * <p>One vertex is 24 bytes, little-endian in the buffer:
 * <pre>
 * offset  size  field     GL attribute (location, type, normalized)
 *      0    12  position  0, 3 x float32, no
 *     12     4  color     1, 4 x uint8 (R,G,B,A), yes
 *     16     4  uv        2, 2 x uint16, yes (0..65535 maps to 0..1)
 *     20     2  light     3, 2 x uint8 (block, sky; each 0..15), no
 *     22     2  padding   unused, always written as zero
 * </pre>
 *
 * <p>Choices: position stays float32 because chunk-local coordinates need
 * sub-block precision. Color is already 8-bit per channel in any texture
 * pipeline, so it packs losslessly. Atlas UVs live in [0,1], so uint16
 * normalized gives ~1.5e-5 steps, far below one texel of any sane atlas.
 * Light levels are small integers (0..15), one byte each keeps the shader
 * side trivial. The 2 padding bytes round the stride to 24 so every vertex
 * starts 4-byte aligned for the float position.
 */
public final class VertexFormat {

    public static final int STRIDE_BYTES = 24;

    public static final int POSITION_OFFSET = 0;
    public static final int COLOR_OFFSET = 12;
    public static final int UV_OFFSET = 16;
    public static final int LIGHT_OFFSET = 20;
    public static final int PADDING_OFFSET = 22;
    public static final int PADDING_BYTES = 2;

    /** Attribute locations; must match the layout qualifiers in chunk.vert. */
    public static final int POSITION_LOCATION = 0;
    public static final int COLOR_LOCATION = 1;
    public static final int UV_LOCATION = 2;
    public static final int LIGHT_LOCATION = 3;

    public static final int MAX_LIGHT = 15;
    public static final int MAX_UV_QUANTIZED = 0xFFFF;

    private VertexFormat() {
    }
}
