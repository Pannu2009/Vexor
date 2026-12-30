package com.arzh.vexor.swiftdraw.feature.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.compat.IrisCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectSortedMaps;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.layers.WolfCollarLayer;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;

/**
 * Buffer source that defers draws: geometry submitted per render type
 * accumulates in pending builders and is flushed in a controlled order
 * at batch end, instead of flushing whenever the render type changes.
 * Consolidatable layers merge consecutive submissions into one builder,
 * which is where the draw-call saving comes from.
 *
 * Layer identity is by reference, except under Iris (which wraps render
 * types), where value equality is used.
 */
public class BatchableBufferSource extends MultiBufferSource.BufferSource implements AutoCloseable {

    /** Layer-name marker: such layers move to the end of the draw order on re-submit. */
    private static final String RENDER_LAST_MARKER = "swiftdraw:renderlast";
    private static final int SORT_ON_UPLOAD_OFFSET = 100_000_000;

    private static final ByteBufferBuilder NO_FALLBACK = new ByteBufferBuilder(0);

    /** Pending builders per layer, in first-submit order of the layer. */
    protected final Map<RenderType, ReferenceSet<BufferBuilder>> pendingBuffers =
        IrisCompat.IRIS_LOADED ? new Object2ObjectLinkedOpenHashMap<>() : new Reference2ObjectLinkedOpenHashMap<>();
    /** Layers with pending geometry, in draw-submission order. */
    protected final Set<RenderType> activeLayers =
        IrisCompat.IRIS_LOADED ? new ObjectLinkedOpenHashSet<>() : new ReferenceLinkedOpenHashSet<>();

    /** A non-fixed layer followed another one: flush non-fixed layers before fixed ones. */
    protected boolean drawFallbackLayersFirst;

    public BatchableBufferSource() {
        this(Object2ObjectSortedMaps.emptyMap());
    }

    public BatchableBufferSource(SequencedMap<RenderType, ByteBufferBuilder> layerBuffers) {
        this(NO_FALLBACK, layerBuffers);
    }

    public BatchableBufferSource(ByteBufferBuilder fallbackBuffer,
                                 SequencedMap<RenderType, ByteBufferBuilder> layerBuffers) {
        super(fallbackBuffer, layerBuffers);
    }

    @Override
    public VertexConsumer getBuffer(RenderType layer) {
        noteLayerSwitch(layer);

        boolean consolidatable = layer.canConsolidateConsecutiveGeometry();
        boolean alreadyPending = consolidatable && pendingBuffers.containsKey(layer);

        BufferBuilder builder;
        if (alreadyPending) {
            builder = pendingBuffers.get(layer).iterator().next();
        } else if (consolidatable && fixedBuffers.containsKey(layer)) {
            builder = newBuilder(fixedBuffers.get(layer), layer);
        } else {
            builder = newBuilder(nextAllocator(), layer);
            lastSharedType = layer;
        }

        if (alreadyPending) {
            maybeMoveToEnd(layer);
        } else {
            pendingBuffers.computeIfAbsent(layer, k -> new ReferenceLinkedOpenHashSet<>()).add(builder);
            activeLayers.add(layer);
        }
        return builder;
    }

    /** Tracks shared-buffer layer switches that force fallback-first flushing. */
    private void noteLayerSwitch(RenderType layer) {
        if (!drawFallbackLayersFirst && lastSharedType != null && lastSharedType != layer
                && !fixedBuffers.containsKey(lastSharedType)) {
            drawFallbackLayersFirst = true;
        }
    }

    private BufferBuilder newBuilder(ByteBufferBuilder allocator, RenderType layer) {
        if (IrisCompat.IRIS_LOADED) {
            IrisCompat.skipExtension.set(!IrisCompat.isRenderingLevel.getAsBoolean());
        }
        try {
            return new BufferBuilder(allocator, layer.mode(), layer.format());
        } finally {
            if (IrisCompat.IRIS_LOADED) {
                IrisCompat.skipExtension.set(false);
            }
        }
    }

    /** Re-submitted layers keep their slot, unless last-usage ordering applies. */
    private void maybeMoveToEnd(RenderType layer) {
        boolean lastUsage = SwiftDraw.config.debug_only_use_last_usage_for_batch_ordering
            || layer.name.contains(RENDER_LAST_MARKER);
        if (lastUsage && activeLayers.contains(layer)) {
            activeLayers.remove(layer);
            activeLayers.add(layer);
        }
    }

    /** Reuses the shared allocator when it is free, else borrows from the pool. */
    private ByteBufferBuilder nextAllocator() {
        if (sharedBuffer != NO_FALLBACK && lastSharedType == null && sharedBuffer.pointer != 0L) {
            return sharedBuffer;
        }
        return BufferAllocatorPool.borrowBufferAllocator();
    }

    @Override
    public void endBatch(RenderType layer) {
        if (drawFallbackLayersFirst) {
            endLastBatch();
        }
        drawDirect(layer);
    }

    /** Flushes all active non-fixed layers in draw order. */
    @Override
    public void endLastBatch() {
        lastSharedType = null;
        drawFallbackLayersFirst = false;

        List<RenderType> toDraw = new ArrayList<>();
        for (RenderType layer : activeLayers) {
            if (!fixedBuffers.containsKey(layer)) {
                toDraw.add(layer);
            }
        }
        toDraw.sort(Comparator.comparingInt(this::getLayerOrder));
        for (RenderType layer : toDraw) {
            endBatch(layer);
        }
    }

    @Override
    public void endBatch() {
        if (activeLayers.isEmpty()) {
            close();
            return;
        }
        endLastBatch();
        for (RenderType layer : fixedBuffers.keySet()) {
            endBatch(layer);
        }
    }

    /** Draws one layer's pending geometry right now and recycles its allocators. */
    public void drawDirect(RenderType layer) {
        boolean irisOutsideLevel = IrisCompat.IRIS_LOADED && !IrisCompat.isRenderingLevel.getAsBoolean();
        if (irisOutsideLevel) {
            IrisCompat.renderWithExtendedVertexFormat.accept(false);
        }
        try {
            activeLayers.remove(layer);
            Set<BufferBuilder> builders = pendingBuffers.remove(layer);
            if (builders != null) {
                for (BufferBuilder builder : builders) {
                    ByteBufferBuilder previous = sharedBuffer;
                    sharedBuffer = builder.buffer;
                    endBatch(layer, builder);
                    sharedBuffer = previous;
                    BufferAllocatorPool.returnBufferAllocatorSafe(builder.buffer);
                }
            }
            if (lastSharedType == layer) {
                lastSharedType = null;
            }
        } finally {
            if (irisOutsideLevel) {
                IrisCompat.renderWithExtendedVertexFormat.accept(true);
            }
        }
    }

    /** Discards all pending geometry without drawing it. */
    @Override
    public void close() {
        lastSharedType = null;
        drawFallbackLayersFirst = false;
        for (Set<BufferBuilder> builders : pendingBuffers.values()) {
            for (BufferBuilder builder : builders) {
                MeshData mesh = builder.build();
                if (mesh != null) {
                    mesh.close();
                }
                BufferAllocatorPool.returnBufferAllocatorSafe(builder.buffer);
            }
        }
        activeLayers.clear();
        pendingBuffers.clear();
    }

    public boolean hasActiveLayers() {
        return !activeLayers.isEmpty();
    }

    /**
     * Draw priority; lower draws first. Layered entity textures (horse
     * markings over base, villager profession over type, ...) must keep
     * their stacking, and sorted-on-upload layers go last.
     */
    protected int getLayerOrder(RenderType layer) {
        if (layer == null) {
            return Integer.MAX_VALUE;
        }
        int order = textureOrder(layer);
        return layer.sortOnUpload() ? SORT_ON_UPLOAD_OFFSET + order : order;
    }

    private int textureOrder(RenderType layer) {
        if (!(layer instanceof RenderType.CompositeRenderType composite)) {
            return 0;
        }
        ResourceLocation texture = composite.state().textureState.cutoutTexture().orElse(null);
        if (texture == null) {
            return 0;
        }
        String path = texture.getPath();
        if (path.startsWith("textures/entity/horse/")) {
            String rest = path.substring("textures/entity/horse/".length());
            if (rest.startsWith("horse_markings")) {
                return 2;
            }
            return rest.startsWith("armor/") ? 3 : 1;
        }
        if (texture.toString().startsWith("minecraft:textures/entity/wolf/")) {
            return texture.equals(WolfCollarLayer.WOLF_COLLAR_LOCATION) ? 2 : 1;
        }
        if (path.startsWith("textures/entity/villager/")) {
            String rest = path.substring("textures/entity/villager/".length());
            if (rest.startsWith("profession_level/")) {
                return 4;
            }
            if (rest.startsWith("profession/")) {
                return 3;
            }
            return rest.startsWith("type/") ? 2 : 1;
        }
        if (texture.equals(Sheets.ARMOR_TRIMS_SHEET)) {
            return 1;
        }
        if (isTextLayer(layer.name)) {
            // Vanilla text draws over custom-font layers.
            return texture.getNamespace().equals("minecraft") ? 2 : 1;
        }
        if (texture.getNamespace().equals("cataclysm")) {
            if (path.equals("textures/entity/maledictus/phantom_halberd.png")) {
                return 2;
            }
            if (path.equals("textures/entity/maledictus/phantom_halberd_discard.png")) {
                return 1;
            }
        }
        return 0;
    }

    private static boolean isTextLayer(String name) {
        return name.startsWith("text") || name.startsWith("neoforge_text") || name.startsWith("forge_text");
    }
}
