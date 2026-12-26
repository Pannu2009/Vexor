package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.LocalQuad;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * VEXOR's terrain vertex format: 32-byte stride, little-endian, defined and
 * justified in docs/design/draw.md. Summary:
 *
 * <pre>
 * offset 0   position  3 x i16 fixed point, 1/256 block, MODEL-LOCAL only
 * offset 6   flags     u16 (QuadPaint.FLAG_*)
 * offset 8   uv        2 x f32
 * offset 16  colour    u32, R in lowest byte
 * offset 20  light     u32 = block level u16 | sky level u16 &lt;&lt; 16, each 0..15
 * offset 24  normal    3 x i8 scaled by 127
 * offset 27  material  u8
 * offset 28  reserved  u32, written as zero
 * </pre>
 *
 * The encoder never sees a section origin; coordinates are written exactly
 * as the LocalQuad carries them. Origin is applied once, later, by
 * {@link SectionTransform}.
 */
public final class QuadVertexLayout {

    public static final int STRIDE_BYTES = 32;
    public static final int QUAD_BYTES = STRIDE_BYTES * LocalQuad.VERTICES;

    public static final int OFFSET_POSITION = 0;
    public static final int OFFSET_FLAGS = 6;
    public static final int OFFSET_UV = 8;
    public static final int OFFSET_COLOUR = 16;
    public static final int OFFSET_LIGHT = 20;
    public static final int OFFSET_NORMAL = 24;
    public static final int OFFSET_MATERIAL = 27;
    public static final int OFFSET_RESERVED = 28;

    /**
     * Fixed-point steps per block. 256 makes 1/16-block model grids exact
     * (16 steps per model pixel) while i16 range still spans -128..+127.996
     * blocks, far beyond LocalQuad's -32..+48 local window.
     */
    public static final int POSITION_STEPS_PER_BLOCK = 256;

    /** Normal components are stored as round(component * 127), clamped. */
    public static final float NORMAL_SCALE = 127.0f;

    private QuadVertexLayout() {
    }

    /** One decoded vertex; the exact inverse of what encode wrote. */
    public record DecodedVertex(
            float x, float y, float z,
            int flags,
            float u, float v,
            int colour,
            int blockLight, int skyLight,
            float normalX, float normalY, float normalZ,
            int materialIndex) {
    }

    /**
     * Writes 4 vertices (128 bytes) at {@code byteOffset} in {@code out}.
     * The buffer's byte order is forced little-endian for the write and
     * restored afterwards, so host endianness can never leak into the format.
     */
    public static void writeVertexBytes(LocalQuad quad, QuadPaint paint, ByteBuffer out, int byteOffset) {
        if (byteOffset < 0 || byteOffset + QUAD_BYTES > out.capacity()) {
            throw new IndexOutOfBoundsException(
                    "quad needs " + QUAD_BYTES + " bytes at " + byteOffset
                            + ", buffer capacity " + out.capacity());
        }
        ByteOrder previous = out.order();
        out.order(ByteOrder.LITTLE_ENDIAN);
        try {
            float invLen = 1.0f / (float) Math.sqrt(
                    paint.normalX() * paint.normalX()
                            + paint.normalY() * paint.normalY()
                            + paint.normalZ() * paint.normalZ());
            byte nx = quantiseNormal(paint.normalX() * invLen);
            byte ny = quantiseNormal(paint.normalY() * invLen);
            byte nz = quantiseNormal(paint.normalZ() * invLen);
            int lightWord = (paint.blockLight() & 0xFFFF) | ((paint.skyLight() & 0xFFFF) << 16);

            for (int i = 0; i < LocalQuad.VERTICES; i++) {
                int base = byteOffset + i * STRIDE_BYTES;
                out.putShort(base + OFFSET_POSITION, quantisePosition(quad.x(i)));
                out.putShort(base + OFFSET_POSITION + 2, quantisePosition(quad.y(i)));
                out.putShort(base + OFFSET_POSITION + 4, quantisePosition(quad.z(i)));
                out.putShort(base + OFFSET_FLAGS, (short) paint.flags());
                out.putFloat(base + OFFSET_UV, paint.uvs()[i * 2]);
                out.putFloat(base + OFFSET_UV + 4, paint.uvs()[i * 2 + 1]);
                out.putInt(base + OFFSET_COLOUR, paint.colours()[i]);
                out.putInt(base + OFFSET_LIGHT, lightWord);
                out.put(base + OFFSET_NORMAL, nx);
                out.put(base + OFFSET_NORMAL + 1, ny);
                out.put(base + OFFSET_NORMAL + 2, nz);
                out.put(base + OFFSET_MATERIAL, (byte) paint.materialIndex());
                out.putInt(base + OFFSET_RESERVED, 0);
            }
        } finally {
            out.order(previous);
        }
    }

    /** Convenience: encode into a fresh little-endian buffer of QUAD_BYTES. */
    public static ByteBuffer encodeToBuffer(LocalQuad quad, QuadPaint paint) {
        ByteBuffer buffer = ByteBuffer.allocate(QUAD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        writeVertexBytes(quad, paint, buffer, 0);
        return buffer;
    }

    /** Decodes the vertex at {@code byteOffset}; inverse of {@link #encode}. */
    public static DecodedVertex decodeVertex(ByteBuffer in, int byteOffset) {
        if (byteOffset < 0 || byteOffset + STRIDE_BYTES > in.capacity()) {
            throw new IndexOutOfBoundsException(
                    "vertex needs " + STRIDE_BYTES + " bytes at " + byteOffset
                            + ", buffer capacity " + in.capacity());
        }
        ByteOrder previous = in.order();
        in.order(ByteOrder.LITTLE_ENDIAN);
        try {
            int lightWord = in.getInt(byteOffset + OFFSET_LIGHT);
            return new DecodedVertex(
                    in.getShort(byteOffset + OFFSET_POSITION) / (float) POSITION_STEPS_PER_BLOCK,
                    in.getShort(byteOffset + OFFSET_POSITION + 2) / (float) POSITION_STEPS_PER_BLOCK,
                    in.getShort(byteOffset + OFFSET_POSITION + 4) / (float) POSITION_STEPS_PER_BLOCK,
                    in.getShort(byteOffset + OFFSET_FLAGS) & 0xFFFF,
                    in.getFloat(byteOffset + OFFSET_UV),
                    in.getFloat(byteOffset + OFFSET_UV + 4),
                    in.getInt(byteOffset + OFFSET_COLOUR),
                    lightWord & 0xFFFF,
                    (lightWord >>> 16) & 0xFFFF,
                    in.get(byteOffset + OFFSET_NORMAL) / NORMAL_SCALE,
                    in.get(byteOffset + OFFSET_NORMAL + 1) / NORMAL_SCALE,
                    in.get(byteOffset + OFFSET_NORMAL + 2) / NORMAL_SCALE,
                    in.get(byteOffset + OFFSET_MATERIAL) & 0xFF);
        } finally {
            in.order(previous);
        }
    }

    private static short quantisePosition(float blocks) {
        // LocalQuad already bounds coordinates to -32..+48, well inside the
        // i16 fixed-point range; round-to-nearest keeps grid-aligned models exact.
        return (short) Math.round(blocks * POSITION_STEPS_PER_BLOCK);
    }

    private static byte quantiseNormal(float component) {
        int scaled = Math.round(component * NORMAL_SCALE);
        return (byte) Math.max(-127, Math.min(127, scaled));
    }
}
