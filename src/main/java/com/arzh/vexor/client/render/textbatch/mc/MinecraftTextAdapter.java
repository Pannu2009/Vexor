package com.arzh.vexor.client.render.textbatch.mc;

import com.arzh.vexor.client.render.textbatch.GlyphQuad;
import com.arzh.vexor.client.render.textbatch.GlyphSink;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.VertexConsumer;

import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * Minecraft-facing {@link GlyphSink}: converts glyph quads to vertices on
 * a caller-owned buffer source.
 *
 * <p><b>Compile-unverified:</b> no Minecraft jars were available when this
 * was written; signatures below are from public 1.21.1 API knowledge and
 * must be checked against real mappings before shipping. Runtime NOT_RUN.
 *
 * <p>Minecraft APIs used: {@code MultiBufferSource.getBuffer(RenderType)},
 * {@code RenderType.text(ResourceLocation)} (and {@code textSeeThrough}
 * is NOT used), {@code VertexConsumer.addVertex(float,float,float)},
 * {@code setColor(int,int,int,int)}, {@code setUv(float,float)},
 * {@code setOverlay(int)}, {@code setLight(int)},
 * {@code setNormal(float,float,float)}, {@code OverlayTexture.NO_OVERLAY},
 * {@code ResourceLocation}.
 *
 * <p>Atlas/state mapping is the caller's: atlasId resolves to a texture
 * via the supplied function; stateKey is currently required to be 0
 * (single text state) — nonzero keys fail loudly so the batcher falls
 * back to immediate drawing instead of silently using wrong state.
 * Buffer flushing/endBatch ownership stays with the caller.
 */
public final class MinecraftTextAdapter implements GlyphSink {

    private final MultiBufferSource buffers;
    private final IntFunction<ResourceLocation> atlasTexture;

    public MinecraftTextAdapter(MultiBufferSource buffers,
                                IntFunction<ResourceLocation> atlasTexture) {
        this.buffers = Objects.requireNonNull(buffers, "buffers");
        this.atlasTexture = Objects.requireNonNull(atlasTexture, "atlasTexture");
    }

    @Override
    public void drawRun(int atlasId, int stateKey, List<GlyphQuad> quads) {
        VertexConsumer consumer = consumerFor(atlasId, stateKey);
        for (GlyphQuad quad : quads) {
            writeGlyphQuad(consumer, quad);
        }
    }

    @Override
    public void drawOne(GlyphQuad quad) {
        writeGlyphQuad(consumerFor(quad.atlasId(), quad.stateKey()), quad);
    }

    private VertexConsumer consumerFor(int atlasId, int stateKey) {
        if (stateKey != 0) {
            throw new IllegalStateException(
                    "unsupported text stateKey " + stateKey + " (adapter supports 0 only)");
        }
        ResourceLocation texture = Objects.requireNonNull(
                atlasTexture.apply(atlasId), "atlas texture for id " + atlasId);
        return buffers.getBuffer(RenderType.text(texture));
    }

    private static void writeGlyphQuad(VertexConsumer consumer, GlyphQuad q) {
        int a = (q.argb() >>> 24) & 0xFF;
        int r = (q.argb() >>> 16) & 0xFF;
        int g = (q.argb() >>> 8) & 0xFF;
        int b = q.argb() & 0xFF;
        // Packed light: block light in low nibble position of the standard
        // lightmap coordinate; sky component mirrors block for text.
        int packedLight = (q.lightLevel() << 4) | (q.lightLevel() << 20);
        vertex(consumer, q.x0(), q.y0(), q.u0(), q.v0(), r, g, b, a, packedLight);
        vertex(consumer, q.x1(), q.y1(), q.u1(), q.v0(), r, g, b, a, packedLight);
        vertex(consumer, q.x2(), q.y2(), q.u1(), q.v1(), r, g, b, a, packedLight);
        vertex(consumer, q.x3(), q.y3(), q.u0(), q.v1(), r, g, b, a, packedLight);
    }

    private static void vertex(VertexConsumer consumer, float x, float y,
                               float u, float v, int r, int g, int b, int a,
                               int packedLight) {
        consumer.addVertex(x, y, 0.0F)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(packedLight)
                .setNormal(0.0F, 0.0F, 1.0F);
    }
}
