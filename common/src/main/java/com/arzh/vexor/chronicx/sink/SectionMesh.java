package com.arzh.vexor.chronicx.sink;
import com.arzh.vexor.chronicx.shader.VertexFormat;
import java.util.Objects;
/**
 * One section/layer mesh ready for GPU upload: packed 24-byte vertices
 * (Phase 1 VertexFormat, section-local positions) plus triangle indices
 * local to this mesh (0-based; the arena offset rides in baseVertex).
 * Empty mesh (0 vertices) means "this layer is now empty" and removes
 * any previous upload. Immutable; arrays are defensively copied.
 */
public final class SectionMesh {
    private final byte[] vertices; private final int[] indices;
    public SectionMesh(byte[] packedVertices, int[] indices) {
        Objects.requireNonNull(packedVertices, "packedVertices");
        Objects.requireNonNull(indices, "indices");
        if (packedVertices.length % VertexFormat.STRIDE_BYTES != 0)
            throw new IllegalArgumentException("vertex bytes " + packedVertices.length
                + " not a multiple of stride " + VertexFormat.STRIDE_BYTES);
        int vc = packedVertices.length / VertexFormat.STRIDE_BYTES;
        if (indices.length % 3 != 0)
            throw new IllegalArgumentException("index count " + indices.length + " not a multiple of 3");
        if ((vc == 0) != (indices.length == 0))
            throw new IllegalArgumentException("vertices and indices must both be empty or both present");
        for (int i : indices)
            if (i < 0 || i >= vc) throw new IllegalArgumentException("index " + i + " outside vertex count " + vc);
        this.vertices = packedVertices.clone(); this.indices = indices.clone();
    }
    public static SectionMesh empty() { return new SectionMesh(new byte[0], new int[0]); }
    public boolean isEmpty() { return vertices.length == 0; }
    public int vertexCount() { return vertices.length / VertexFormat.STRIDE_BYTES; }
    public int indexCount() { return indices.length; }
    byte[] vertexBytes() { return vertices; }
    int[] indices() { return indices; }
}
