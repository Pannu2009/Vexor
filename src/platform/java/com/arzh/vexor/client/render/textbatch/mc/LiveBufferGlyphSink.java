package com.arzh.vexor.client.render.textbatch.mc;

import com.arzh.vexor.client.render.textbatch.GlyphQuad;
import com.arzh.vexor.client.render.textbatch.GlyphSink;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * {@link GlyphSink} that resolves the live vanilla buffer source on every
 * draw, so one long-lived batcher survives world/screen changes.
 *
 * <p>Verified locally against neoforge-21.1.268-merged.jar (javap):
 * {@code Minecraft.renderBuffers()}, {@code RenderBuffers.bufferSource()},
 * {@code MultiBufferSource.getBuffer(RenderType)}.
 *
 * <p>Buffer flushing ({@code endBatch}) stays vanilla-owned: this sink
 * only writes vertices. // VERIFY L7-1: vertices written at the hook
 * points below are flushed by vanilla later in the same frame, in an
 * order that keeps VEXOR text correctly layered against vanilla text.
 * If not, the adapter must expose per-run endBatch and this class must
 * call it — that changes ordering and needs an in-game check.
 *
 * <p>Coordinates are written verbatim (z=0, no pose transform): submitters
 * must supply already-transformed coordinates for their pass.
 * // VERIFY L7-2: HUD (gui-scaled) vs level/sign (pose-transformed)
 * coordinate spaces at each future call site.
 */
public final class LiveBufferGlyphSink implements GlyphSink {

    private final IntFunction<ResourceLocation> atlasTexture;

    public LiveBufferGlyphSink(IntFunction<ResourceLocation> atlasTexture) {
        this.atlasTexture = Objects.requireNonNull(atlasTexture, "atlasTexture");
    }

    /** True when a live buffer source exists right now. Never throws. */
    public boolean bufferReady() {
        try {
            return buffersOrNull() != null;
        } catch (Throwable failure) {
            return false;
        }
    }

    @Override
    public void drawRun(int atlasId, int stateKey, List<GlyphQuad> quads) {
        adapter().drawRun(atlasId, stateKey, quads);
    }

    @Override
    public void drawOne(GlyphQuad quad) {
        adapter().drawOne(quad);
    }

    private MinecraftTextAdapter adapter() {
        MultiBufferSource buffers = buffersOrNull();
        if (buffers == null) {
            // Batcher treats this as fail-open (immediate retry, then
            // drop + gate trip). Hooks check bufferReady() before
            // flushing so this path should stay unreachable in practice.
            throw new IllegalStateException("no live Minecraft buffer source");
        }
        return new MinecraftTextAdapter(buffers, atlasTexture);
    }

    private static MultiBufferSource buffersOrNull() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.renderBuffers() == null) {
            return null;
        }
        return minecraft.renderBuffers().bufferSource();
    }
}
