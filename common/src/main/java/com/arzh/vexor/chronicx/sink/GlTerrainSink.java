package com.arzh.vexor.chronicx.sink;

import com.arzh.vexor.chronicx.gl.ChunkShader;
import com.arzh.vexor.chronicx.gl.Gl;
import com.arzh.vexor.chronicx.gl.GlBuffer;
import com.arzh.vexor.chronicx.gl.RenderState;
import com.arzh.vexor.chronicx.gl.VertexArray;
import com.arzh.vexor.chronicx.gpu.BufferArena;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.shader.VertexFormat;
import com.arzh.vexor.chronicx.visibility.Aabb;
import com.arzh.vexor.chronicx.visibility.Frustum;
import com.arzh.vexor.chronicx.visibility.Plane;
import com.arzh.vexor.chronicx.visibility.SectionPos;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Real GL terrain sink (Lane B, own code, 2026-12-28): the missing piece
 * between the Phase 2 host seam and the Phase 2 GL submission layer.
 *
 * <p>Owns one vertex arena + one index arena (fixed capacity, free-list
 * reuse via Phase 1 BufferArena), one VAO in the 24-byte vertex format,
 * and three compiled shader variants. Section meshes are uploaded once,
 * drawn per layer with a per-section camera-relative uChunkOffset uniform
 * (closing the Phase 2 "one offset per pass" gap), sorted front-to-back
 * for opaque/cutout (early-z) and back-to-front for blended layers.
 *
 * <p>Failure contract: not initialised, shader compile failure, a section
 * that did not fit, or a GL error all make {@link #ready()} false so the
 * host leaves vanilla drawing. A draw that already issued calls returns
 * true even if a later GL error is seen, because asking vanilla to redraw
 * the same layer would double-blend translucent geometry; the sink just
 * stops being ready for the next frame.
 *
 * <p>State contract: if the Gl object also implements GlStateQuery, the
 * caller's program/VAO/texture/state is snapshot and restored. Otherwise
 * the sink unbinds its VAO/program and restores depth-write on, blend off
 * (documented defaults, not a true restore — a gap, see README).
 *
 * <p>Render thread only. No Sodium code or shaders were used; GLSL in
 * resources/chronicx/shaders is written for this lane.
 */
public final class GlTerrainSink implements TerrainSink {

    public record Stats(int drawCalls, long indices, int sections, int stateCalls, int culled) {}

    private record Entry(BufferArena.Allocation vertices, BufferArena.Allocation indices,
                         int vertexCount, int indexCount) {}

    private final Gl gl;
    private final long vertexCapacityBytes, indexCapacityBytes;
    private final String vertexSource, fragmentSource;
    private final boolean checkErrors;

    private ChunkShader opaque, cutout, translucent;
    private GlBuffer vertexBuffer, indexBuffer;
    private VertexArray vao;
    private BufferArena vertexArena, indexArena;
    private final RenderState.Tracker stateTracker;
    private final Map<TerrainLayer, Map<SectionKey, Entry>> sections = new EnumMap<>(TerrainLayer.class);
    private final Set<String> failedSections = new HashSet<>();
    private boolean initialised;
    private String lastError;
    private Stats lastStats = new Stats(0, 0, 0, 0, 0);

    public GlTerrainSink(Gl gl, long vertexCapacityBytes, long indexCapacityBytes,
                         String vertexSource, String fragmentSource) {
        this(gl, vertexCapacityBytes, indexCapacityBytes, vertexSource, fragmentSource, true);
    }

    public GlTerrainSink(Gl gl, long vertexCapacityBytes, long indexCapacityBytes,
                         String vertexSource, String fragmentSource, boolean checkErrors) {
        if (gl == null || vertexSource == null || fragmentSource == null)
            throw new IllegalArgumentException("gl and shader sources are required");
        if (vertexCapacityBytes <= 0 || vertexCapacityBytes % VertexFormat.STRIDE_BYTES != 0)
            throw new IllegalArgumentException("vertex capacity must be a positive multiple of "
                    + VertexFormat.STRIDE_BYTES + ": " + vertexCapacityBytes);
        if (indexCapacityBytes <= 0 || indexCapacityBytes % 4 != 0)
            throw new IllegalArgumentException("index capacity must be a positive multiple of 4: "
                    + indexCapacityBytes);
        this.gl = gl;
        this.vertexCapacityBytes = vertexCapacityBytes;
        this.indexCapacityBytes = indexCapacityBytes;
        this.vertexSource = vertexSource;
        this.fragmentSource = fragmentSource;
        this.checkErrors = checkErrors;
        this.stateTracker = new RenderState.Tracker(gl);
        for (TerrainLayer layer : TerrainLayer.values()) sections.put(layer, new HashMap<>());
    }

    /** Compile shaders and allocate GPU objects. False (not throw) on any
     *  failure, with partial objects freed, so the host falls back cleanly. */
    public boolean init() {
        if (initialised) return true;
        try {
            opaque = ChunkShader.compile(gl, ChunkShader.Variant.OPAQUE, vertexSource, fragmentSource);
            cutout = ChunkShader.compile(gl, ChunkShader.Variant.CUTOUT, vertexSource, fragmentSource);
            translucent = ChunkShader.compile(gl, ChunkShader.Variant.TRANSLUCENT, vertexSource, fragmentSource);
            vertexBuffer = GlBuffer.vertexBuffer(gl, vertexCapacityBytes, GlBuffer.Usage.DYNAMIC);
            indexBuffer = GlBuffer.indexBuffer(gl, indexCapacityBytes, GlBuffer.Usage.DYNAMIC);
            vao = VertexArray.createChunk(gl, vertexBuffer, indexBuffer, VertexArray.IndexType.U32);
            vertexArena = new BufferArena(vertexCapacityBytes, 8, VertexFormat.STRIDE_BYTES);
            indexArena = new BufferArena(indexCapacityBytes, 4, 4);
            gl.bindVertexArray(0);
            gl.useProgram(0);
            initialised = true;
            lastError = null;
            return true;
        } catch (RuntimeException e) {
            lastError = e.toString();
            releaseAll();
            return false;
        }
    }

    @Override public boolean ready() { return initialised && failedSections.isEmpty(); }
    public String lastError() { return lastError; }
    public Stats lastStats() { return lastStats; }
    public int sectionCount(TerrainLayer layer) { return sections.get(layer).size(); }
    public long vertexBytesUsed() { return vertexArena == null ? 0 : vertexArena.stats().usedBytes; }
    public long indexBytesUsed() { return indexArena == null ? 0 : indexArena.stats().usedBytes; }

    @Override
    public boolean uploadSection(TerrainLayer layer, SectionKey key, SectionMesh mesh) {
        if (layer == null || key == null || mesh == null)
            throw new IllegalArgumentException("layer, key and mesh are required");
        String failId = layer + "@" + key;
        if (!initialised) { failedSections.add(failId); return false; }
        Map<SectionKey, Entry> map = sections.get(layer);
        if (mesh.isEmpty()) {
            Entry old = map.remove(key);
            if (old != null) free(old);
            failedSections.remove(failId);
            return true;
        }
        // Allocate and upload the replacement first; only then drop the old
        // entry, so a failed remesh keeps the previous geometry drawable.
        BufferArena.Allocation v = vertexArena.allocate(mesh.vertexBytes().length, 8);
        BufferArena.Allocation idx = v == null ? null
                : indexArena.allocate((long) mesh.indexCount() * 4, 4);
        if (v == null || idx == null || v.offset() % VertexFormat.STRIDE_BYTES != 0) {
            if (v != null) vertexArena.free(v);
            if (idx != null) indexArena.free(idx);
            failedSections.add(failId);
            lastError = "arena full uploading " + failId + " (vertices "
                    + mesh.vertexBytes().length + "B, indices " + mesh.indexCount() + ")";
            return false;
        }
        try {
            vertexBuffer.write(v.offset(), mesh.vertexBytes(), 0, mesh.vertexBytes().length);
            ByteBuffer ib = ByteBuffer.allocateDirect(mesh.indexCount() * 4)
                    .order(ByteOrder.nativeOrder());
            for (int i : mesh.indices()) ib.putInt(i);
            ib.flip();
            indexBuffer.upload(idx.offset(), ib);
        } catch (RuntimeException e) {
            vertexArena.free(v); indexArena.free(idx);
            failedSections.add(failId);
            lastError = e.toString();
            return false;
        }
        Entry old = map.put(key, new Entry(v, idx, mesh.vertexCount(), mesh.indexCount()));
        if (old != null) free(old);
        failedSections.remove(failId);
        return true;
    }

    private void free(Entry e) { vertexArena.free(e.vertices()); indexArena.free(e.indices()); }

    @Override public void removeSection(SectionKey key) {
        if (key == null) return;
        for (TerrainLayer layer : TerrainLayer.values()) {
            Entry old = sections.get(layer).remove(key);
            if (old != null && vertexArena != null) free(old);
            failedSections.remove(layer + "@" + key);
        }
    }

    private ChunkShader shaderFor(TerrainLayer layer) {
        return switch (layer) {
            case OPAQUE -> opaque;
            case CUTOUT, CUTOUT_MIPPED -> cutout;
            case TRANSLUCENT, TRIPWIRE -> translucent;
        };
    }

    private static RenderState stateFor(TerrainLayer layer) {
        return layer.blended() ? RenderState.TRANSLUCENT : RenderState.OPAQUE;
    }

    @Override
    public boolean drawLayer(TerrainLayer layer, FrameParams frame) {
        if (layer == null || frame == null || !ready() || frame.atlasTexture <= 0) return false;
        Map<SectionKey, Entry> map = sections.get(layer);
        if (map.isEmpty()) { lastStats = new Stats(0, 0, 0, 0, 0); return true; }

        // Real draw-set cull: only sections intersecting this frame's
        // frustum (box grown 2 blocks for model overflow) and within the
        // distance radius are submitted. Uploaded-but-off-screen sections
        // cost no draw call and no vertex work.
        Frustum frustum = worldFrustum(frame);
        double maxDistSq = frame.maxDrawDistance > 0
                ? frame.maxDrawDistance * frame.maxDrawDistance : Double.POSITIVE_INFINITY;
        List<Map.Entry<SectionKey, Entry>> ordered = new ArrayList<>(map.size());
        int culled = 0;
        for (Map.Entry<SectionKey, Entry> e : map.entrySet()) {
            SectionKey k = e.getKey();
            Aabb box = Aabb.ofSection(new SectionPos(k.x(), k.y(), k.z()), 16.0);
            if (box.distanceSquaredTo(frame.cameraX, frame.cameraY, frame.cameraZ) > maxDistSq
                    || (frustum != null && !frustum.isVisible(box.expanded(2.0)))) {
                culled++;
                continue;
            }
            ordered.add(e);
        }
        if (ordered.isEmpty()) { lastStats = new Stats(0, 0, 0, 0, culled); return true; }
        boolean blended = layer.blended();
        ordered.sort((a, b) -> {
            double da = a.getKey().distanceSqToCentre(frame.cameraX, frame.cameraY, frame.cameraZ);
            double db = b.getKey().distanceSqToCentre(frame.cameraX, frame.cameraY, frame.cameraZ);
            return blended ? Double.compare(db, da) : Double.compare(da, db);
        });

        Snapshot snap = gl instanceof GlStateQuery q ? Snapshot.capture(q, gl, frame.atlasTextureUnit) : null;
        int draws = 0; long indices = 0;
        try {
            ChunkShader shader = shaderFor(layer);
            ChunkShader.Uniforms u = new ChunkShader.Uniforms();
            u.modelViewProjection = frame.modelViewProjection;
            u.cameraX = u.cameraY = u.cameraZ = 0f; // camera-relative space
            u.atlasTextureUnit = frame.atlasTextureUnit;
            u.alphaCutoff = frame.alphaCutoff;
            u.ambient = frame.ambient;
            u.skyBrightness = frame.skyBrightness;
            u.fogR = frame.fogR; u.fogG = frame.fogG; u.fogB = frame.fogB;
            u.fogStart = frame.fogStart; u.fogEnd = frame.fogEnd;
            shader.bind(gl, frame.atlasTexture, u);
            vao.bind();
            stateTracker.invalidate(); // caller state unknown at layer entry
            int stateCalls = stateTracker.apply(stateFor(layer));
            for (Map.Entry<SectionKey, Entry> e : ordered) {
                SectionKey k = e.getKey(); Entry en = e.getValue();
                shader.program().setVec3(ChunkShader.U_CHUNK_OFFSET,
                        (float) (k.originX() - frame.cameraX),
                        (float) (k.originY() - frame.cameraY),
                        (float) (k.originZ() - frame.cameraZ));
                gl.drawElementsBaseVertex(Gl.TRIANGLES, en.indexCount(), Gl.UNSIGNED_INT,
                        en.indices().offset(), (int) (en.vertices().offset() / VertexFormat.STRIDE_BYTES));
                draws++; indices += en.indexCount();
            }
            lastStats = new Stats(draws, indices, ordered.size(), stateCalls, culled);
        } catch (RuntimeException e) {
            lastError = e.toString();
            failedSections.add("draw:" + layer); // stop being ready; see class doc
            return draws > 0;
        } finally {
            restore(snap);
        }
        if (checkErrors) {
            int err = gl.getError();
            if (err != Gl.NO_ERROR) {
                lastError = "GL error 0x" + Integer.toHexString(err) + " after " + layer;
                failedSections.add("draw:" + layer);
            }
        }
        return true;
    }

    /**
     * World-space frustum from the frame's camera-relative MVP: extract
     * planes in camera-relative space, then shift each plane constant by
     * the camera position (a.p + (d - a.cam) >= 0). Null on any degenerate
     * matrix, in which case only the distance cull applies this frame.
     */
    private static Frustum worldFrustum(FrameParams frame) {
        try {
            double[] m = new double[16];
            for (int i = 0; i < 16; i++) m[i] = frame.modelViewProjection[i];
            Frustum relative = Frustum.fromViewProjection(m);
            Plane[] planes = new Plane[6];
            for (int i = 0; i < 6; i++) {
                Plane pl = relative.plane(i);
                double d = pl.d() - (pl.a() * frame.cameraX
                        + pl.b() * frame.cameraY + pl.c() * frame.cameraZ);
                planes[i] = Plane.of(pl.a(), pl.b(), pl.c(), d);
            }
            return Frustum.ofPlanes(planes[0], planes[1], planes[2],
                    planes[3], planes[4], planes[5]);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void restore(Snapshot snap) {
        stateTracker.invalidate();
        if (snap != null) { snap.restore(gl); return; }
        gl.bindVertexArray(0);
        gl.useProgram(0);
        gl.depthMask(true);
        gl.disable(Gl.BLEND);
    }

    private record Snapshot(int program, int vao, int activeTexture, int texture,
                            int frameUnit, int frameUnitTexture,
                            boolean depthTest, boolean blend, boolean cull, boolean depthWrite,
                            int depthFunc, int blendSrc, int blendDst, int cullFace) {
        static Snapshot capture(GlStateQuery q, Gl gl, int frameUnit) {
            int active = q.getInteger(GlStateQuery.ACTIVE_TEXTURE);
            int texture = q.getInteger(GlStateQuery.TEXTURE_BINDING_2D);
            // Texture bindings are per-unit: also snapshot the unit the sink
            // is about to bind the atlas on, or it would leak that binding.
            gl.activeTexture(Gl.TEXTURE0 + frameUnit);
            int frameTexture = q.getInteger(GlStateQuery.TEXTURE_BINDING_2D);
            gl.activeTexture(active);
            return new Snapshot(q.getInteger(GlStateQuery.CURRENT_PROGRAM),
                    q.getInteger(GlStateQuery.VERTEX_ARRAY_BINDING),
                    active, texture, frameUnit, frameTexture,
                    q.isEnabled(Gl.DEPTH_TEST), q.isEnabled(Gl.BLEND), q.isEnabled(Gl.CULL_FACE),
                    q.getInteger(GlStateQuery.DEPTH_WRITEMASK) != 0,
                    q.getInteger(GlStateQuery.DEPTH_FUNC),
                    q.getInteger(GlStateQuery.BLEND_SRC_RGB),
                    q.getInteger(GlStateQuery.BLEND_DST_RGB),
                    q.getInteger(GlStateQuery.CULL_FACE_MODE));
        }
        void restore(Gl gl) {
            gl.bindVertexArray(vao);
            gl.useProgram(program);
            gl.activeTexture(Gl.TEXTURE0 + frameUnit);
            gl.bindTexture(Gl.TEXTURE_2D, frameUnitTexture);
            gl.activeTexture(activeTexture);
            gl.bindTexture(Gl.TEXTURE_2D, texture);
            if (depthTest) gl.enable(Gl.DEPTH_TEST); else gl.disable(Gl.DEPTH_TEST);
            gl.depthMask(depthWrite);
            gl.depthFunc(depthFunc);
            if (blend) gl.enable(Gl.BLEND); else gl.disable(Gl.BLEND);
            gl.blendFunc(blendSrc, blendDst);
            if (cull) gl.enable(Gl.CULL_FACE); else gl.disable(Gl.CULL_FACE);
            gl.cullFace(cullFace);
        }
    }

    @Override
    public void releaseAll() {
        if (vao != null) { vao.close(); vao = null; }
        if (vertexBuffer != null) { vertexBuffer.close(); vertexBuffer = null; }
        if (indexBuffer != null) { indexBuffer.close(); indexBuffer = null; }
        if (opaque != null) { opaque.close(); opaque = null; }
        if (cutout != null) { cutout.close(); cutout = null; }
        if (translucent != null) { translucent.close(); translucent = null; }
        for (Map<SectionKey, Entry> m : sections.values()) m.clear();
        failedSections.clear();
        vertexArena = null; indexArena = null;
        initialised = false;
        stateTracker.invalidate();
    }
}
