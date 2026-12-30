package com.arzh.vexor.swiftdraw.injection.mixins.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.core.BatchableBufferSource;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.util.SequencedMap;

@Mixin(MultiBufferSource.class)
public interface MixinVertexConsumerProvider {

    /**
     * Every buffer source the game builds becomes batchable, unless the
     * debug escape hatch is on. The fallback buffer is handed through
     * untouched: other code may still hold and use it directly.
     */
    @Overwrite
    static MultiBufferSource.BufferSource immediateWithBuffers(SequencedMap<RenderType, ByteBufferBuilder> layerBuffers, ByteBufferBuilder fallbackBuffer) {
        if (SwiftDraw.config.debug_only_and_not_recommended_disable_universal_batching) {
            return new MultiBufferSource.BufferSource(fallbackBuffer, layerBuffers);
        }
        return new BatchableBufferSource(fallbackBuffer, layerBuffers);
    }
}
