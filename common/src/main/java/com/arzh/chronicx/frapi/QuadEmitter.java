package com.arzh.chronicx.frapi;

import java.util.Objects;

/**
 * Fluent quad builder bound to a {@link MeshSink}: set material/cull face
 * once, then emit quad after quad. Vertex state resets after each emit;
 * material and cull face persist until changed.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own builder API from ChronicX-SPEC.md section 4. The public
 * Fabric Renderer API has an emitter concept at the behaviour level; this
 * type's names and shape are original and an adapter bridges the two
 * (see SPEC.md). No Fabric API code is reproduced.
 *
 * <p>Not thread-safe: one emitter per meshing task (spec section 3.3).
 */
public final class QuadEmitter {

    private final MeshSink sink;
    private MaterialSpec material = MaterialSpec.DEFAULT;
    private int cullFace = QuadData.NO_CULL_FACE;
    private QuadData.Builder current = new QuadData.Builder();
    private int emitted = 0;

    public QuadEmitter(MeshSink sink) {
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    public QuadEmitter material(MaterialSpec material) {
        this.material = Objects.requireNonNull(material, "material");
        return this;
    }

    public QuadEmitter cullFace(int face) {
        if (face < QuadData.NO_CULL_FACE || face > 5) {
            throw new IllegalArgumentException("cullFace must be -1..5, got " + face);
        }
        this.cullFace = face;
        return this;
    }

    public QuadEmitter vertex(int i, float x, float y, float z,
                              float u, float v, int argb, int packedLight) {
        current.vertex(i, x, y, z, u, v, argb, packedLight);
        return this;
    }

    /** Convenience: a unit-cube face's worth of vertices is the caller's job;
     *  this sets all four vertices from flat arrays (positions 12, uvs 8). */
    public QuadEmitter vertices(float[] positions, float[] uvs,
                                int[] argb, int[] packedLights) {
        if (positions.length != 12 || uvs.length != 8
                || argb.length != 4 || packedLights.length != 4) {
            throw new IllegalArgumentException(
                    "need positions[12], uvs[8], argb[4], packedLights[4]");
        }
        for (int i = 0; i < 4; i++) {
            vertex(i, positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2],
                    uvs[i * 2], uvs[i * 2 + 1], argb[i], packedLights[i]);
        }
        return this;
    }

    /**
     * Builds the current quad and hands it to the sink.
     *
     * @throws IllegalStateException if any vertex was never set; the
     *         half-built quad is discarded either way, so the emitter
     *         stays usable after a producer bug (spec section 4.6).
     */
    public QuadData emit() {
        try {
            QuadData quad = current.material(material).cullFace(cullFace).build();
            sink.accept(quad);
            emitted++;
            return quad;
        } finally {
            current = new QuadData.Builder();
        }
    }

    public int emittedCount() { return emitted; }
    public MaterialSpec material() { return material; }
    public int cullFace() { return cullFace; }
}
