package com.arzh.vexor.chronicx.sink;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
/**
 * Host-facing seam, mirroring Phase 2 host TerrainDrawSink semantics
 * without a NeoForge/JOML dependency: ready() gates vanilla suppression,
 * drawLayer returning false means "let vanilla draw instead", and a sink
 * failure must degrade to vanilla, never to a hole. The NeoForge adapter
 * (host lane) converts its matrices/camera into FrameParams and delegates.
 * All methods: render thread only.
 */
public interface TerrainSink {
    boolean ready();
    boolean drawLayer(TerrainLayer layer, FrameParams frame);
    /** Upload/replace one section layer. False = could not store it (arena
     *  full / not initialised); the sink then reports not-ready until that
     *  section is stored or removed, so vanilla is never suppressed over
     *  missing geometry. */
    boolean uploadSection(TerrainLayer layer, SectionKey key, SectionMesh mesh);
    void removeSection(SectionKey key);
    void releaseAll();
}
