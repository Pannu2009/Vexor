package com.arzh.vexor.swiftdraw.injection.mixins.core.compat.iris;

import com.arzh.vexor.swiftdraw.feature.core.BatchableBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
@Pseudo
public abstract class MixinIris_ShadowRenderer {

    @Shadow
    @Final
    private RenderBuffers buffers;

    // Outline geometry written during the shadow pass is never drawn or
    // cleared by Iris; drop it here instead of letting it pile up.
    @Inject(method = "renderShadows", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V"))
    private void swiftdraw$dropOutlineLeak(CallbackInfo ci) {
        if (this.buffers.outlineBufferSource().outlineBufferSource instanceof BatchableBufferSource batchable) {
            batchable.close();
        }
    }
}
