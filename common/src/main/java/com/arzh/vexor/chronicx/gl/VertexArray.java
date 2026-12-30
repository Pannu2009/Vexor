package com.arzh.vexor.chronicx.gl;

import com.arzh.vexor.chronicx.shader.VertexFormat;

/**
 * A VAO wired for the Phase 1 24-byte chunk vertex format:
 * <pre>
 *   loc 0  position  3 x float32          offset  0
 *   loc 1  color     4 x uint8 normalized offset 12
 *   loc 2  uv        2 x uint16 normalized offset 16
 *   loc 3  light     2 x uint8 raw 0..15  offset 20
 *   stride 24 (2 padding bytes at 22)
 * </pre>
 * Light is deliberately <em>not</em> normalized: the shader wants the raw
 * 0..15 level to run its own falloff curve, and normalizing would squash
 * it to 0..0.059 and lose the integer steps to float rounding.
 *
 * <p>Setup order matters in GL: {@code glVertexAttribPointer} captures
 * whichever ARRAY_BUFFER is bound at call time, and the ELEMENT_ARRAY_BUFFER
 * binding is VAO state. So {@link #create} binds the VAO first, then the
 * vertex buffer, declares attributes, then binds the index buffer — all
 * while the VAO is current. Afterwards, one {@link #bind()} restores the
 * whole arrangement; the caller must not rebind ELEMENT_ARRAY_BUFFER while
 * this VAO is bound or it would rewrite the VAO's index source.
 */
public final class VertexArray implements AutoCloseable {

    /** Index element width. Chunk meshes exceed 65,535 vertices easily, so U32 is the norm. */
    public enum IndexType {
        U8(Gl.UNSIGNED_BYTE, 1), U16(Gl.UNSIGNED_SHORT, 2), U32(Gl.UNSIGNED_INT, 4);
        final int glValue;
        public final int bytes;
        IndexType(int glValue, int bytes) { this.glValue = glValue; this.bytes = bytes; }
        /** Largest vertex index this type can address. */
        public long maxIndex() { return bytes == 4 ? 0xFFFFFFFFL : (1L << (bytes * 8)) - 1; }
    }

    private final Gl gl;
    private int handle;
    private final IndexType indexType; // null when no index buffer attached
    private final long vertexCapacity; // vertices that fit in the vertex buffer
    private final long indexCapacity;  // indices that fit in the index buffer (0 if none)

    private VertexArray(Gl gl, int handle, IndexType indexType,
                        long vertexCapacity, long indexCapacity) {
        this.gl = gl; this.handle = handle; this.indexType = indexType;
        this.vertexCapacity = vertexCapacity; this.indexCapacity = indexCapacity;
    }

    /** VAO over a chunk vertex buffer, optionally with an index buffer (may be null). */
    public static VertexArray createChunk(Gl gl, GlBuffer vertices, GlBuffer indices, IndexType indexType) {
        if (gl == null || vertices == null) throw new IllegalArgumentException("gl and vertex buffer are required");
        if (vertices.target() != Gl.ARRAY_BUFFER)
            throw new IllegalArgumentException("vertex buffer must be an ARRAY_BUFFER");
        if ((indices == null) != (indexType == null))
            throw new IllegalArgumentException("index buffer and index type must be given together");
        if (indices != null && indices.target() != Gl.ELEMENT_ARRAY_BUFFER)
            throw new IllegalArgumentException("index buffer must be an ELEMENT_ARRAY_BUFFER");
        if (vertices.capacityBytes() % VertexFormat.STRIDE_BYTES != 0)
            throw new IllegalArgumentException("vertex buffer capacity " + vertices.capacityBytes()
                    + " is not a whole number of " + VertexFormat.STRIDE_BYTES + "-byte vertices");

        int vao = gl.genVertexArray();
        if (vao == 0) throw new GlException("glGenVertexArrays returned 0");
        gl.bindVertexArray(vao);
        vertices.bind();
        attrib(gl, VertexFormat.POSITION_LOCATION, 3, Gl.FLOAT, false, VertexFormat.POSITION_OFFSET);
        attrib(gl, VertexFormat.COLOR_LOCATION, 4, Gl.UNSIGNED_BYTE, true, VertexFormat.COLOR_OFFSET);
        attrib(gl, VertexFormat.UV_LOCATION, 2, Gl.UNSIGNED_SHORT, true, VertexFormat.UV_OFFSET);
        attrib(gl, VertexFormat.LIGHT_LOCATION, 2, Gl.UNSIGNED_BYTE, false, VertexFormat.LIGHT_OFFSET);
        long indexCapacity = 0;
        if (indices != null) {
            indices.bind(); // captured as this VAO's element buffer
            indexCapacity = indices.capacityBytes() / indexType.bytes;
        }
        gl.bindVertexArray(0);
        return new VertexArray(gl, vao, indexType,
                vertices.capacityBytes() / VertexFormat.STRIDE_BYTES, indexCapacity);
    }

    private static void attrib(Gl gl, int location, int components, int type,
                               boolean normalized, int offset) {
        gl.vertexAttribPointer(location, components, type, normalized,
                VertexFormat.STRIDE_BYTES, offset);
        gl.enableVertexAttribArray(location);
    }

    public void bind() { checkOpen(); gl.bindVertexArray(handle); }
    public void unbind() { gl.bindVertexArray(0); }
    public int handle() { checkOpen(); return handle; }
    public boolean isClosed() { return handle == 0; }
    public boolean isIndexed() { return indexType != null; }
    public IndexType indexType() { return indexType; }
    public long vertexCapacity() { return vertexCapacity; }
    public long indexCapacity() { return indexCapacity; }

    @Override public void close() {
        if (handle != 0) {
            gl.deleteVertexArray(handle);
            handle = 0;
        }
    }

    private void checkOpen() {
        if (handle == 0) throw new IllegalStateException("VertexArray is closed");
    }
}
