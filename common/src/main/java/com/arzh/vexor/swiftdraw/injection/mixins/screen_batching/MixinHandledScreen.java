package com.arzh.vexor.swiftdraw.injection.mixins.screen_batching;

import com.arzh.vexor.swiftdraw.feature.batching.BatchingBuffers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractContainerScreen.class, priority = 500)
public abstract class MixinHandledScreen {

    @Unique
    private MultiBufferSource.BufferSource swiftdraw$buffersBeforeScreen;

    // Batch from the first hovered-slot read until the labels are drawn.
    @Inject(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;hoveredSlot:Lnet/minecraft/world/inventory/Slot;", ordinal = 0))
    private void swiftdraw$openScreenBatch(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.swiftdraw$buffersBeforeScreen = BatchingBuffers.beginHudBatching(graphics);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;renderLabels(Lnet/minecraft/client/gui/GuiGraphics;II)V"))
    private void swiftdraw$closeScreenBatch(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        BatchingBuffers.endHudBatching(graphics, this.swiftdraw$buffersBeforeScreen);
    }
}
