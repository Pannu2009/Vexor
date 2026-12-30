package com.arzh.vexor.chronicx.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/**
 * Writes and reads vertices in the {@link VertexFormat} layout.
 *
 * <p>All multi-byte fields are little-endian, matching what desktop GL
 * expects from a client buffer on every platform this targets. The packer
 * is stateless; callers own the buffer and its position.
 */
public final class ChunkVertexPacker {

    private ChunkVertexPacker() {
    }

    /** Allocates a direct little-endian buffer sized for {@code vertexCount} vertices. */
    public static ByteBuffer allocate(int vertexCount) {
        if (vertexCount < 0) {
            throw new IllegalArgumentException("vertexCount < 0: " + vertexCount);
        }
        ByteBuffer buffer = ByteBuffer.allocateDirect(vertexCount * VertexFormat.STRIDE_BYTES);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        return buffer;
    }

    /**
     * Packs one vertex at the buffer's current position and advances it by
     * {@link VertexFormat#STRIDE_BYTES}. Out-of-range color, UV, and light
     * inputs are clamped rather than rejected, so a bad tint or light value
     * degrades visually instead of crashing a chunk rebuild.
     */
    public static void pack(ByteBuffer out, PackedVertex vertex) {
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(vertex, "vertex");
        pack(out,
                vertex.x(), vertex.y(), vertex.z(),
                vertex.red(), vertex.green(), vertex.blue(), vertex.alpha(),
                vertex.u(), vertex.v(),
                vertex.blockLight(), vertex.skyLight());
    }

    /** Primitive overload of {@link #pack(ByteBuffer, PackedVertex)} for hot loops. */
    public static void pack(ByteBuffer out,
                            float x, float y, float z,
                            int red, int green, int blue, int alpha,
                            float u, float v,
                            int blockLight, int skyLight) {
        Objects.requireNonNull(out, "out");
        requireLittleEndian(out);
        out.putFloat(x);
        out.putFloat(y);
        out.putFloat(z);
        out.put((byte) clamp(red, 0, 255));
        out.put((byte) clamp(green, 0, 255));
        out.put((byte) clamp(blue, 0, 255));
        out.put((byte) clamp(alpha, 0, 255));
        out.putShort((short) quantizeUv(u));
        out.putShort((short) quantizeUv(v));
        out.put((byte) clamp(blockLight, 0, VertexFormat.MAX_LIGHT));
        out.put((byte) clamp(skyLight, 0, VertexFormat.MAX_LIGHT));
        out.putShort((short) 0);
    }

    /** Reads the vertex at absolute byte offset {@code vertexIndex * STRIDE}. */
    public static PackedVertex unpack(ByteBuffer in, int vertexIndex) {
        Objects.requireNonNull(in, "in");
        requireLittleEndian(in);
        if (vertexIndex < 0) {
            throw new IllegalArgumentException("vertexIndex < 0: " + vertexIndex);
        }
        int base = vertexIndex * VertexFormat.STRIDE_BYTES;
        if (base + VertexFormat.STRIDE_BYTES > in.capacity()) {
            throw new IndexOutOfBoundsException(
                    "vertex " + vertexIndex + " past capacity " + in.capacity());
        }
        return new PackedVertex(
                in.getFloat(base + VertexFormat.POSITION_OFFSET),
                in.getFloat(base + VertexFormat.POSITION_OFFSET + 4),
                in.getFloat(base + VertexFormat.POSITION_OFFSET + 8),
                in.get(base + VertexFormat.COLOR_OFFSET) & 0xFF,
                in.get(base + VertexFormat.COLOR_OFFSET + 1) & 0xFF,
                in.get(base + VertexFormat.COLOR_OFFSET + 2) & 0xFF,
                in.get(base + VertexFormat.COLOR_OFFSET + 3) & 0xFF,
                dequantizeUv(in.getShort(base + VertexFormat.UV_OFFSET) & 0xFFFF),
                dequantizeUv(in.getShort(base + VertexFormat.UV_OFFSET + 2) & 0xFFFF),
                in.get(base + VertexFormat.LIGHT_OFFSET) & 0xFF,
                in.get(base + VertexFormat.LIGHT_OFFSET + 1) & 0xFF);
    }

    /** Maps [0,1] to [0,65535] with rounding; NaN becomes 0. */
    public static int quantizeUv(float value) {
        if (Float.isNaN(value) || value <= 0.0f) {
            return 0;
        }
        if (value >= 1.0f) {
            return VertexFormat.MAX_UV_QUANTIZED;
        }
        return Math.round(value * VertexFormat.MAX_UV_QUANTIZED);
    }

    public static float dequantizeUv(int quantized) {
        return clamp(quantized, 0, VertexFormat.MAX_UV_QUANTIZED)
                / (float) VertexFormat.MAX_UV_QUANTIZED;
    }

    static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }

    private static void requireLittleEndian(ByteBuffer buffer) {
        if (buffer.order() != ByteOrder.LITTLE_ENDIAN) {
            throw new IllegalArgumentException(
                    "buffer must be LITTLE_ENDIAN, was " + buffer.order());
        }
    }
}
