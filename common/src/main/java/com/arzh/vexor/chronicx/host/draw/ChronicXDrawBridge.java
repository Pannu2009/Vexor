package com.arzh.vexor.chronicx.host.draw;

import com.arzh.vexor.chronicx.host.core.HostConfig;
import com.arzh.vexor.chronicx.host.core.HostMode;
import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.meshing.EmittedQuad;
import com.arzh.vexor.chronicx.meshing.ModelLayer;
import com.arzh.vexor.chronicx.pipeline.MeshOutcome;
import com.arzh.vexor.chronicx.shader.ChunkVertexPacker;
import com.arzh.vexor.chronicx.sink.SectionMesh;
import com.arzh.vexor.chronicx.sink.lwjgl.LwjglGlWithStateQuery;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Audit 26.28 draw bridge: packs accepted ChronicX meshes, uploads them
 * to the GL sink, and draws a terrain layer only when the suppression
 * verdict allows it. Default mode is OFF; SUPPRESS is explicit opt-in
 * (-Dvexor.chronicx.mode=suppress) until boot/parity proof. Any failure
 * returns false and the existing renderer draws that pass instead.
 * Render thread only.
 */
public final class ChronicXDrawBridge {
    private static volatile ChronicXDrawBridge instance;
    public static ChronicXDrawBridge instance() { return instance; }
    public static void install(ChronicXDrawBridge b) { instance = b; }

    private final HostConfig config;
    private final Supplier<Map<Integer,String>> spriteKeys;
    private TerrainDrawWiring wiring;
    private boolean initFailed;
    private boolean frameBegun;

    public ChronicXDrawBridge(HostConfig config, Supplier<Map<Integer,String>> spriteKeys) {
        this.config = config;
        this.spriteKeys = spriteKeys;
    }

    public HostMode mode() { return config.mode(); }
    public boolean ready() { return wiring != null && wiring.ready(); }
    public boolean suppressing() { return frameBegun && wiring != null
            && wiring.verdict() != null && wiring.verdict().suppressVanilla(); }

    private boolean ensureInit() {
        if (wiring != null) return true;
        if (initFailed || config.mode() == HostMode.OFF) return false;
        try {
            wiring = new TerrainDrawWiring(GlTerrainDrawSink.createFromClasspath(
                    new LwjglGlWithStateQuery(),
                    "/chronicx/shaders/chunk.vert", "/chronicx/shaders/chunk.frag"));
            if (!wiring.init()) { initFailed = true; wiring = null; return false; }
            return true;
        } catch (Throwable t) {
            initFailed = true; wiring = null; return false;
        }
    }

    /** Outcome listener: upload accepted meshes (all layers, empty clears). */
    public void onOutcome(MeshOutcome outcome, boolean accepted) {
        if (!accepted || !outcome.isCompleted() || outcome.layered() == null) return;
        if (!ensureInit()) return;
        SectionKey key = new SectionKey(outcome.coord().x(), outcome.coord().y(), outcome.coord().z());
        try {
            wiring.uploadSection(TerrainLayer.OPAQUE, key, pack(outcome.layered().quads(ModelLayer.OPAQUE)));
            wiring.uploadSection(TerrainLayer.CUTOUT_MIPPED, key, pack(outcome.layered().quads(ModelLayer.CUTOUT)));
            wiring.uploadSection(TerrainLayer.CUTOUT, key, SectionMesh.empty());
            wiring.uploadSection(TerrainLayer.TRANSLUCENT, key, pack(outcome.layered().quads(ModelLayer.TRANSLUCENT)));
            wiring.uploadSection(TerrainLayer.TRIPWIRE, key, SectionMesh.empty());
        } catch (Throwable ignored) {}
    }

    private SectionMesh pack(List<EmittedQuad> quads) {
        if (quads.isEmpty()) return SectionMesh.empty();
        Map<Integer,String> keys = spriteKeys.get();
        TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        ByteBuffer buf = ChunkVertexPacker.allocate(quads.size() * 4);
        buf.order(ByteOrder.LITTLE_ENDIAN);
        List<Integer> indices = new ArrayList<>(quads.size() * 12);
        int base = 0;
        for (EmittedQuad q : quads) {
            float u0=0,v0=0,u1=1,v1=1;
            String k = keys.get(q.spriteId());
            if (k != null) {
                String id = k.startsWith("block:") ? k.substring(6)
                        : k.startsWith("fluid:") ? k.substring(6) : k;
                try {
                    TextureAtlasSprite s = atlas.getSprite(ResourceLocation.parse(id));
                    u0=s.getU0(); v0=s.getV0(); u1=s.getU1(); v1=s.getV1();
                } catch (Throwable ignored) {}
            }
            for (int vtx=0; vtx<4; vtx++) {
                ChunkVertexPacker.pack(buf,
                    q.position(vtx,0), q.position(vtx,1), q.position(vtx,2),
                    Math.round(q.colour(vtx,0)*255), Math.round(q.colour(vtx,1)*255),
                    Math.round(q.colour(vtx,2)*255), Math.round(q.colour(vtx,3)*255),
                    u0 + q.u(vtx)*(u1-u0), v0 + q.v(vtx)*(v1-v0),
                    Math.round(q.blockLight(vtx)), Math.round(q.skyLight(vtx)));
            }
            int[] idx = q.indices();
            for (int i : idx) indices.add(base + i);
            if (q.doubleSided()) for (int i=idx.length-1;i>=0;i--) indices.add(base + idx[i]);
            base += 4;
        }
        byte[] verts = new byte[buf.position()];
        buf.flip(); buf.get(verts);
        return new SectionMesh(verts, indices.stream().mapToInt(Integer::intValue).toArray());
    }

    /** Begin frame once (setupRender). coverage from host runtime. */
    public void beginFrame(double coverage, boolean levelPresent) {
        frameBegun = false;
        if (config.mode() == HostMode.OFF || !ensureInit()) return;
        wiring.beginFrame(config, coverage, false, levelPresent);
        frameBegun = true;
    }

    /** True = ChronicX drew this pass, skip fallback. */
    public boolean drawPass(TerrainLayer layer, Matrix4fc projection, Matrix4fc modelView,
                            double camX, double camY, double camZ) {
        if (!frameBegun || wiring == null) return false;
        try {
            float[] mvp = new Matrix4f(projection).mul(modelView).get(new float[16]);
            int atlas = Minecraft.getInstance().getTextureManager()
                    .getTexture(TextureAtlas.LOCATION_BLOCKS).getId();
            int renderDistance = Minecraft.getInstance().options.renderDistance().get();
            DrawFrame frame = new DrawFrame.Builder().mvp(mvp)
                    .camera(camX, camY, camZ).atlas(atlas, 0)
                    .maxDrawDistance((renderDistance + 2.0) * 16.0).build();
            return wiring.drawLayer(layer, frame);
        } catch (Throwable t) { return false; }
    }

    public void removeSection(SectionKey key) { if (wiring != null) wiring.removeSection(key); }
    public void onLevelUnload() { if (wiring != null) wiring.onLevelUnload(); frameBegun=false; }
}
