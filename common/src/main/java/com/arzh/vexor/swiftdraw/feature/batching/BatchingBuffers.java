package com.arzh.vexor.swiftdraw.feature.batching;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

import java.util.SequencedMap;
import java.util.Set;

/**
 * Lazily created shared buffer sources plus the HUD-batching swap
 * helpers used by the mixin lane around GUI rendering.
 */
public final class BatchingBuffers {

    private static final int FALLBACK_CAPACITY = 786432;

    private static MultiBufferSource.BufferSource entitySource;
    private static HudBatchingBufferSource hudSource;
    private static boolean hudBatching;

    private BatchingBuffers() {
    }

    /** Plain (non-batching) source for entity rendering that must not batch. */
    public static MultiBufferSource.BufferSource getNonBatchingEntityVertexConsumers() {
        if (entitySource == null) {
            entitySource = new MultiBufferSource.BufferSource(
                new ByteBufferBuilder(FALLBACK_CAPACITY), fixedLayerBuffers());
        }
        return entitySource;
    }

    public static HudBatchingBufferSource getHudBatchingVertexConsumers() {
        if (hudSource == null) {
            hudSource = new HudBatchingBufferSource(
                new ByteBufferBuilder(FALLBACK_CAPACITY), fixedLayerBuffers());
        }
        return hudSource;
    }

    /** Fixed allocators mirroring vanilla's fixed layers and their sizes. */
    private static SequencedMap<RenderType, ByteBufferBuilder> fixedLayerBuffers() {
        Set<RenderType> layers = Minecraft.getInstance().renderBuffers().bufferSource().fixedBuffers.keySet();
        SequencedMap<RenderType, ByteBufferBuilder> buffers = new Object2ObjectLinkedOpenHashMap<>(layers.size());
        for (RenderType layer : layers) {
            buffers.put(layer, new ByteBufferBuilder(layer.bufferSize()));
        }
        return buffers;
    }

    /** Runs GUI code with the HUD batching source installed, flushing around it. */
    public static void runBatched(GuiGraphics graphics, Runnable runnable) {
        MultiBufferSource.BufferSource previous = beginHudBatching(graphics);
        try {
            runnable.run();
            graphics.flush();
        } finally {
            graphics.bufferSource = previous;
            hudBatching = false;
        }
    }

    /** Installs the HUD batching source; returns the source to restore later. */
    public static MultiBufferSource.BufferSource beginHudBatching(GuiGraphics graphics) {
        graphics.flush();
        MultiBufferSource.BufferSource previous = graphics.bufferSource;
        graphics.bufferSource = getHudBatchingVertexConsumers();
        hudBatching = true;
        return previous;
    }

    public static void endHudBatching(GuiGraphics graphics, MultiBufferSource.BufferSource previous) {
        graphics.flush();
        graphics.bufferSource = previous;
        hudBatching = false;
    }

    public static boolean isHudBatching() {
        return hudBatching;
    }

    /**
     * Flushes pending HUD geometry when safe to do so (not mid-draw),
     * with shader colour forced white and full state restored after.
     */
    public static void tryForceDrawHudBuffers() {
        if (hudSource == null || hudSource.isCurrentlyDrawing() || !hudSource.hasActiveLayers()) {
            return;
        }
        RenderSystemState saved = RenderSystemState.current();
        try {
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            hudSource.endBatch();
        } finally {
            saved.apply();
        }
    }

    /**
     * Render type that delegates its identity to a wrapped layer and runs
     * extra actions around the wrapped setup/clear (e.g. lighting).
     */
    public static class WrappedRenderLayer extends RenderType {

        public WrappedRenderLayer(RenderType wrapped, Runnable extraSetup, Runnable extraClear) {
            super(wrapped.name, wrapped.format(), wrapped.mode(), wrapped.bufferSize(),
                wrapped.affectsCrumbling(), wrapped.sortOnUpload(),
                () -> {
                    wrapped.setupRenderState();
                    extraSetup.run();
                },
                () -> {
                    wrapped.clearRenderState();
                    extraClear.run();
                });
        }
    }
}
