package com.arzh.vexor.chronicx.gl;

import com.arzh.vexor.chronicx.gpu.DrawBatch;

import java.util.List;

/**
 * Turns Phase 1 {@link DrawBatch} descriptors into real GL draw calls.
 *
 * <p>Entry-point choice per batch (all four shapes are exercised in tests):
 * <pre>
 *   indexed,   instances &gt; 1 : glDrawElementsInstancedBaseVertex
 *   indexed,   instances == 1 : glDrawElementsBaseVertex (baseVertex may be 0)
 *   plain,     instances &gt; 1 : glDrawArraysInstanced
 *   plain,     instances == 1 : glDrawArrays
 * </pre>
 * Base-vertex draws are what let many chunk meshes share one vertex arena:
 * each mesh's indices stay small (0-based within the mesh) and the arena
 * offset rides in {@code baseVertex} instead of being baked into every
 * index at upload time — so a mesh can move in the arena without
 * re-uploading its index data.
 *
 * <p>Every batch is range-checked against the VAO's buffer capacities
 * <em>before any draw is issued</em>: a bad batch late in the list must not
 * leave a half-drawn frame behind, and reading past a buffer is undefined
 * behaviour on real drivers. Validation is O(batches) integer compares —
 * cheap next to the draw calls themselves.
 */
public final class DrawSubmitter {

    private final Gl gl;
    private final RenderState.Tracker stateTracker;

    public DrawSubmitter(Gl gl) {
        if (gl == null) throw new IllegalArgumentException("gl is required");
        this.gl = gl;
        this.stateTracker = new RenderState.Tracker(gl);
    }

    public RenderState.Tracker stateTracker() { return stateTracker; }

    /** Outcome of one submit: what was actually issued, for HUD/debug counters. */
    public static final class Stats {
        public final int drawCalls;
        public final long primitives;
        public final long vertices; // element count x instances, indexed counts indices
        public final int stateCalls;
        Stats(int drawCalls, long primitives, long vertices, int stateCalls) {
            this.drawCalls = drawCalls; this.primitives = primitives;
            this.vertices = vertices; this.stateCalls = stateCalls;
        }
        @Override public String toString() {
            return "Stats{draws=" + drawCalls + ", primitives=" + primitives
                    + ", elements=" + vertices + ", stateCalls=" + stateCalls + "}";
        }
    }

    /**
     * Bind program + VAO, apply state, issue every batch. The caller sets
     * uniforms/textures between {@code program.use()} equivalents — use
     * {@link #submit} when defaults suffice, or bind manually and call
     * {@link #drawBatches} when per-pass uniforms are needed.
     */
    public Stats submit(ShaderProgram program, VertexArray vao,
                        RenderState state, List<DrawBatch> batches) {
        if (program == null) throw new IllegalArgumentException("program is required");
        validate(vao, batches);
        program.use();
        vao.bind();
        int stateCalls = stateTracker.apply(state);
        return drawValidated(vao, batches, stateCalls);
    }

    /** Issue batches assuming program/VAO/state are already bound by the caller. */
    public Stats drawBatches(VertexArray vao, List<DrawBatch> batches) {
        validate(vao, batches);
        return drawValidated(vao, batches, 0);
    }

    private Stats drawValidated(VertexArray vao, List<DrawBatch> batches, int stateCalls) {
        long primitives = 0, elements = 0;
        for (DrawBatch b : batches) {
            int mode = glMode(b.primitive());
            if (b.isIndexed()) {
                long byteOffset = b.firstIndex() * (long) vao.indexType().bytes;
                if (b.instanceCount() > 1) {
                    gl.drawElementsInstancedBaseVertex(mode, b.indexCount(),
                            vao.indexType().glValue, byteOffset, b.instanceCount(), b.baseVertex());
                } else {
                    gl.drawElementsBaseVertex(mode, b.indexCount(),
                            vao.indexType().glValue, byteOffset, b.baseVertex());
                }
            } else if (b.instanceCount() > 1) {
                gl.drawArraysInstanced(mode, checkedInt(b.firstVertex(), "firstVertex"),
                        b.vertexCount(), b.instanceCount());
            } else {
                gl.drawArrays(mode, checkedInt(b.firstVertex(), "firstVertex"), b.vertexCount());
            }
            primitives += b.totalPrimitiveCount();
            elements += (long) b.elementCount() * b.instanceCount();
        }
        return new Stats(batches.size(), primitives, elements, stateCalls);
    }

    private void validate(VertexArray vao, List<DrawBatch> batches) {
        if (vao == null || batches == null)
            throw new IllegalArgumentException("vao and batches are required");
        for (int i = 0; i < batches.size(); i++) {
            DrawBatch b = batches.get(i);
            if (b == null) throw new IllegalArgumentException("batch " + i + " is null");
            if (b.isIndexed()) {
                if (!vao.isIndexed())
                    throw new IllegalArgumentException("batch " + i + " is indexed but the VAO has no index buffer");
                if (b.firstIndex() + b.indexCount() > vao.indexCapacity())
                    throw new IndexOutOfBoundsException("batch " + i + " indices ["
                            + b.firstIndex() + ", +" + b.indexCount()
                            + ") exceed index capacity " + vao.indexCapacity());
                // Indices are mesh-local; baseVertex + largest possible local
                // index must stay inside the vertex arena. vertexCount is the
                // mesh's vertex range size (Phase 1 convention).
                if ((long) b.baseVertex() + b.vertexCount() > vao.vertexCapacity())
                    throw new IndexOutOfBoundsException("batch " + i + " vertices base "
                            + b.baseVertex() + " + count " + b.vertexCount()
                            + " exceed vertex capacity " + vao.vertexCapacity());
                if (b.vertexCount() - 1L > vao.indexType().maxIndex())
                    throw new IllegalArgumentException("batch " + i + " vertex range "
                            + b.vertexCount() + " cannot be addressed by " + vao.indexType() + " indices");
            } else {
                if (b.firstVertex() + b.vertexCount() > vao.vertexCapacity())
                    throw new IndexOutOfBoundsException("batch " + i + " vertices ["
                            + b.firstVertex() + ", +" + b.vertexCount()
                            + ") exceed vertex capacity " + vao.vertexCapacity());
                checkedInt(b.firstVertex(), "batch " + i + " firstVertex");
            }
        }
    }

    private static int checkedInt(long value, String what) {
        if (value > Integer.MAX_VALUE)
            throw new IllegalArgumentException(what + " " + value + " exceeds GL int range");
        return (int) value;
    }

    static int glMode(DrawBatch.Primitive p) {
        switch (p) {
            case POINTS: return Gl.POINTS;
            case LINES: return Gl.LINES;
            case LINE_STRIP: return Gl.LINE_STRIP;
            case TRIANGLES: return Gl.TRIANGLES;
            case TRIANGLE_STRIP: return Gl.TRIANGLE_STRIP;
            case TRIANGLE_FAN: return Gl.TRIANGLE_FAN;
            default: throw new AssertionError("unhandled primitive " + p);
        }
    }
}
