package com.arzh.vexor.swiftdraw.injection.mixins.core.compat.rei;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "me.shedaniel.rei.impl.client.gui.widget.BatchedEntryRendererManager", remap = false)
@Pseudo
public abstract class MixinRei_BatchedEntryRendererManager {

    // REI already has a GuiGraphics; render into its buffers so the
    // entries stay in the screen batch instead of the global one.
    @Redirect(method = "renderBatched", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private static MultiBufferSource.BufferSource swiftdraw$screenBuffers(RenderBuffers buffers, @Local(argsOnly = true) GuiGraphics graphics) {
        return graphics.bufferSource();
    }
}
