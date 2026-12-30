package com.arzh.vexor.swiftdraw.feature.batching;

import com.arzh.vexor.swiftdraw.feature.core.BatchableBufferSource;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceObjectImmutablePair;
import it.unimi.dsi.fastutil.objects.ReferenceObjectPair;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.client.renderer.RenderType;

import java.util.SequencedMap;
import java.util.Set;

/**
 * HUD variant of the batching source. Items rendered into the HUD keep
 * their submission-time lighting: while an item is being rendered, its
 * layers are wrapped per lighting state and drawn together when the
 * original layer is flushed.
 */
public class HudBatchingBufferSource extends BatchableBufferSource {

    /** (layer, lighting) -> wrapped layer that reapplies that lighting. */
    private final Object2ObjectMap<ReferenceObjectPair<RenderType, LightingState>, RenderType> lightingVariants =
        new Object2ObjectOpenHashMap<>();
    /** Original layer -> its lighting variants, for grouped flushing. */
    private final Reference2ObjectMap<RenderType, ReferenceSet<RenderType>> variantsByLayer =
        new Reference2ObjectOpenHashMap<>();

    private boolean renderingItem;
    private boolean renderingItemDecorations;
    private boolean currentlyDrawing;

    public HudBatchingBufferSource(ByteBufferBuilder fallbackBuffer,
                                   SequencedMap<RenderType, ByteBufferBuilder> layerBuffers) {
        super(fallbackBuffer, layerBuffers);
    }

    public void setRenderingItem(boolean renderingItem) {
        this.renderingItem = renderingItem;
    }

    public void setRenderingItemDecorations(boolean renderingItemDecorations) {
        this.renderingItemDecorations = renderingItemDecorations;
    }

    public boolean isCurrentlyDrawing() {
        return currentlyDrawing;
    }

    @Override
    public VertexConsumer getBuffer(RenderType layer) {
        if (layer.name.contains("glint")) {
            return super.getBuffer(layer);
        }
        if (renderingItem) {
            return super.getBuffer(lightingVariant(layer));
        }
        if (renderingItemDecorations && layer == RenderType.guiOverlay()) {
            return super.getBuffer(RenderType.gui());
        }
        return super.getBuffer(layer);
    }

    private RenderType lightingVariant(RenderType layer) {
        LightingState lighting = LightingState.current();
        RenderType variant = lightingVariants.computeIfAbsent(
            new ReferenceObjectImmutablePair<>(layer, lighting),
            key -> new BatchingBuffers.WrappedRenderLayer(layer, lighting::saveAndApply, lighting::revert));
        variantsByLayer.computeIfAbsent(layer, key -> new ReferenceOpenHashSet<>()).add(variant);
        return variant;
    }

    @Override
    public void drawDirect(RenderType layer) {
        currentlyDrawing = true;
        try {
            Set<RenderType> variants = variantsByLayer.remove(layer);
            if (variants == null) {
                super.drawDirect(layer);
            } else {
                for (RenderType variant : variants) {
                    super.drawDirect(variant);
                }
            }
        } finally {
            currentlyDrawing = false;
        }
    }

    @Override
    public void endBatch() {
        super.endBatch();
        clearVariantCaches();
    }

    @Override
    public void close() {
        super.close();
        clearVariantCaches();
    }

    private void clearVariantCaches() {
        lightingVariants.clear();
        variantsByLayer.clear();
    }
}
