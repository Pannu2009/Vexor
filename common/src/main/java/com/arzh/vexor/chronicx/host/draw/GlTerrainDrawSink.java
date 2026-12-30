package com.arzh.vexor.chronicx.host.draw;

import com.arzh.vexor.chronicx.gl.Gl;
import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.sink.GlTerrainSink;
import com.arzh.vexor.chronicx.sink.SectionMesh;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Adapter from the host draw seam ({@link TerrainDrawSink}) onto the GL
 * sink ({@link GlTerrainSink}) (Lane B, own code, 2026-12-28).
 *
 * <p>The adapter's whole job is translation and containment:
 * <ul>
 *   <li>host {@link SectionKey} to sink
 *       {@link com.arzh.vexor.chronicx.sink.SectionKey} (same 16-block
 *       section coordinates, different package so neither lane depends on
 *       the other's type);</li>
 *   <li>{@link DrawFrame} to {@code FrameParams};</li>
 *   <li>any runtime failure from below becomes "false / not ready" here,
 *       so nothing throws into the host's draw path and vanilla draws
 *       instead. The reason is kept in {@link #lastError()}.</li>
 * </ul>
 * All geometry, arena, shader, sorting, and GL-state work stays in
 * {@link GlTerrainSink}; this class adds no draw logic of its own.
 *
 * <p>Render thread only. Constructing this adapter does not touch GL:
 * {@link #init()} does, and must be called with a current GL context.
 * Until then {@link #ready()} is false and uploads fail, which is exactly
 * the observe-mode posture: wired, but never suppressing vanilla.
 */
public final class GlTerrainDrawSink implements TerrainDrawSink {

    /**
     * Default arena capacities for {@link #create}. Vertex capacity must be
     * a multiple of the 24-byte vertex stride (48 MiB is; 64 MiB is not),
     * index capacity a multiple of 4. Fixed capacities are the sink lane's
     * current shape; a full arena reports not-ready rather than growing
     * mid-frame.
     */
    public static final long DEFAULT_VERTEX_CAPACITY_BYTES = 48L * 1024 * 1024;
    public static final long DEFAULT_INDEX_CAPACITY_BYTES = 16L * 1024 * 1024;

    private final GlTerrainSink sink;
    private String adapterError;

    /** Wrap an already-constructed sink (tests, custom capacities). */
    public GlTerrainDrawSink(GlTerrainSink sink) {
        if (sink == null) {
            throw new IllegalArgumentException("sink is required");
        }
        this.sink = sink;
    }

    public GlTerrainDrawSink(Gl gl, long vertexCapacityBytes, long indexCapacityBytes,
                             String vertexSource, String fragmentSource) {
        this(new GlTerrainSink(gl, vertexCapacityBytes, indexCapacityBytes,
                vertexSource, fragmentSource));
    }

    /** Default capacities; shader sources supplied by the caller. */
    public static GlTerrainDrawSink create(Gl gl, String vertexSource, String fragmentSource) {
        return new GlTerrainDrawSink(gl, DEFAULT_VERTEX_CAPACITY_BYTES,
                DEFAULT_INDEX_CAPACITY_BYTES, vertexSource, fragmentSource);
    }

    /**
     * Default capacities, shader sources read from classpath resources
     * (e.g. {@code "/chronicx/shaders/chunk.vert"}). Reading happens here,
     * compiling still waits for {@link #init()} on the render thread.
     *
     * @throws IOException if a resource is missing or unreadable; the
     *         caller should then keep the noop sink and stay in observe
     */
    public static GlTerrainDrawSink createFromClasspath(Gl gl, String vertResource,
                                                        String fragResource) throws IOException {
        return create(gl, readResource(vertResource), readResource(fragResource));
    }

    private static String readResource(String resource) throws IOException {
        if (resource == null) {
            throw new IOException("shader resource path is required");
        }
        try (InputStream in = GlTerrainDrawSink.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("shader resource not found: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static com.arzh.vexor.chronicx.sink.SectionKey toSinkKey(SectionKey key) {
        return new com.arzh.vexor.chronicx.sink.SectionKey(key.x(), key.y(), key.z());
    }

    @Override
    public boolean init() {
        try {
            boolean ok = sink.init();
            adapterError = ok ? null : sink.lastError();
            return ok;
        } catch (RuntimeException e) {
            adapterError = e.toString();
            return false;
        }
    }

    @Override
    public boolean ready() {
        try {
            return sink.ready();
        } catch (RuntimeException e) {
            adapterError = e.toString();
            return false;
        }
    }

    @Override
    public boolean drawLayer(TerrainLayer layer, DrawFrame frame) {
        if (layer == null || frame == null || !frame.drawable()) {
            return false;
        }
        try {
            return sink.drawLayer(layer, frame.toFrameParams());
        } catch (RuntimeException e) {
            adapterError = e.toString();
            return false;
        }
    }

    @Override
    public boolean uploadSection(TerrainLayer layer, SectionKey key, SectionMesh mesh) {
        if (layer == null || key == null || mesh == null) {
            adapterError = "uploadSection requires layer, key and mesh";
            return false;
        }
        try {
            boolean ok = sink.uploadSection(layer, toSinkKey(key), mesh);
            if (!ok) {
                adapterError = sink.lastError();
            }
            return ok;
        } catch (RuntimeException e) {
            adapterError = e.toString();
            return false;
        }
    }

    @Override
    public void removeSection(SectionKey key) {
        if (key == null) {
            return;
        }
        try {
            sink.removeSection(toSinkKey(key));
        } catch (RuntimeException e) {
            adapterError = e.toString();
        }
    }

    @Override
    public void releaseAll() {
        try {
            sink.releaseAll();
        } catch (RuntimeException e) {
            adapterError = e.toString();
        }
    }

    @Override
    public String lastError() {
        String sinkError = sink.lastError();
        return sinkError != null ? sinkError : adapterError;
    }

    // Diagnostics passthrough for the debug overlay; not part of the seam.

    /** Draw calls / indices / sections from the most recent layer draw. */
    public GlTerrainSink.Stats lastStats() {
        return sink.lastStats();
    }

    public int sectionCount(TerrainLayer layer) {
        return layer == null ? 0 : sink.sectionCount(layer);
    }

    public long vertexBytesUsed() {
        return sink.vertexBytesUsed();
    }

    public long indexBytesUsed() {
        return sink.indexBytesUsed();
    }
}
