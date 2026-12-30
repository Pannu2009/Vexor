package com.arzh.vexor.chronicx.host.draw;

import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.sink.SectionMesh;

/**
 * Host-facing terrain draw seam (Lane B, own code, 2026-12-28).
 *
 * <p>This is the type the host (section tracking, suppression policy, and
 * eventually the NeoForge adapter) talks to. It deliberately speaks in host
 * types ({@link SectionKey}, {@link TerrainLayer}) and plain per-frame
 * values ({@link DrawFrame}) so no GL, JOML, or Minecraft type leaks into
 * host/core. {@link GlTerrainDrawSink} adapts this seam onto the GL sink in
 * {@code chronicx.sink}; tests and observe-only runs can use {@link #noop()}.
 *
 * <p>Failure contract, inherited from the sink lane: a sink problem must
 * degrade to vanilla drawing, never to a hole and never to an exception
 * escaping into the host's draw path.
 * <ul>
 *   <li>{@link #ready()} false means "do not suppress vanilla this frame";
 *       it feeds {@code SuppressionPolicy}'s draw-sink gate.</li>
 *   <li>{@link #drawLayer} returning false means "this layer was not drawn
 *       by ChronicX; let vanilla draw it". Returning true means ChronicX
 *       drew it and vanilla must not redraw it (double-draw, and for
 *       translucent layers double-blending).</li>
 *   <li>{@link #uploadSection} returning false means the geometry could
 *       not be stored; the sink then reports not-ready until that section
 *       is stored or removed.</li>
 * </ul>
 *
 * <p>All methods: render thread only.
 */
public interface TerrainDrawSink {

    /**
     * Allocate GPU resources / compile shaders. False (not throw) on any
     * failure, with partial resources freed, so the host falls back to
     * vanilla. Idempotent: true if already initialised.
     */
    boolean init();

    /** True only when every uploaded section is drawable right now. */
    boolean ready();

    /**
     * Draw one terrain layer for this frame.
     *
     * @return true if ChronicX drew the layer (suppress vanilla for it),
     *         false if vanilla must draw it instead
     */
    boolean drawLayer(TerrainLayer layer, DrawFrame frame);

    /**
     * Upload or replace one section's mesh for one layer. An empty mesh
     * means "this layer of this section is now empty" and removes any
     * previous upload.
     *
     * @return false if the mesh could not be stored (not initialised,
     *         arena full, bad input); the sink is then not ready
     */
    boolean uploadSection(TerrainLayer layer, SectionKey key, SectionMesh mesh);

    /** Drop every layer of one section. Unknown keys are a no-op. */
    void removeSection(SectionKey key);

    /** Free all GPU resources and forget all sections. Safe to repeat. */
    void releaseAll();

    /** Human-readable last failure, or null if none. Diagnostics only. */
    default String lastError() {
        return null;
    }

    /**
     * A sink that never draws and never claims readiness, so suppression
     * can never engage through it. This is the safe default while ChronicX
     * is in observe mode or before the GL lane is wired in.
     */
    static TerrainDrawSink noop() {
        return Noop.INSTANCE;
    }

    final class Noop implements TerrainDrawSink {
        private static final Noop INSTANCE = new Noop();

        private Noop() {
        }

        @Override public boolean init() { return false; }
        @Override public boolean ready() { return false; }
        @Override public boolean drawLayer(TerrainLayer layer, DrawFrame frame) { return false; }
        @Override public boolean uploadSection(TerrainLayer layer, SectionKey key, SectionMesh mesh) {
            return false;
        }
        @Override public void removeSection(SectionKey key) { }
        @Override public void releaseAll() { }
        @Override public String lastError() { return "no draw sink wired (noop)"; }
    }
}
