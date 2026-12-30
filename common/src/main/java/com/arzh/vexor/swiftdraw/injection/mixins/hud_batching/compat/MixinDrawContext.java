package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching.compat;

import com.arzh.vexor.swiftdraw.feature.batching.HudBatchingBufferSource;
import com.arzh.vexor.swiftdraw.feature.core.BatchableBufferSource;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphics.class)
public abstract class MixinDrawContext {

    @Shadow
    public abstract void flush();

    @Shadow
    public MultiBufferSource.BufferSource bufferSource;

    @Shadow
    @Final
    private PoseStack pose;

    @Shadow
    protected abstract void flushIfManaged();

    @Unique
    private boolean swiftdraw$batchable() {
        return this.bufferSource instanceof BatchableBufferSource;
    }

    @WrapMethod(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V")
    private void swiftdraw$markDecorations(Font font, ItemStack stack, int x, int y, String countText, Operation<Void> original) {
        HudBatchingBufferSource hud = this.bufferSource instanceof HudBatchingBufferSource h ? h : null;
        if (hud != null) {
            hud.setRenderingItemDecorations(true);
        }
        try {
            original.call(font, stack, x, y, countText);
        } finally {
            if (hud != null) {
                hud.setRenderingItemDecorations(false);
            }
        }
    }

    // Flushing a batch must not leak its depth-test state to the caller.
    @WrapMethod(method = "flush()V")
    private void swiftdraw$keepDepthTestState(Operation<Void> original) {
        boolean depthTestWasOn = GlStateManager.DEPTH.mode.enabled;
        original.call();
        if (this.swiftdraw$batchable() && GlStateManager.DEPTH.mode.enabled != depthTestWasOn) {
            if (depthTestWasOn) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
        }
    }

    @Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemCooldowns;getCooldownPercent(Lnet/minecraft/world/item/Item;F)F")), at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(Lnet/minecraft/client/renderer/RenderType;IIIII)V"))
    private void swiftdraw$flushBeforeCooldownFill(CallbackInfo ci) {
        if (this.swiftdraw$batchable()) {
            this.flush();
        }
    }

    @Redirect(method = "applyScissor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;flushIfManaged()V"))
    private void swiftdraw$scissorFlush(GuiGraphics graphics) {
        if (this.swiftdraw$batchable()) {
            this.flush();
        } else {
            this.flushIfManaged();
        }
    }

    // Item overlays sit 200 units toward the viewer. Apply that once, up
    // front, instead of per-overlay, and skip the vanilla translate.
    @Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void swiftdraw$raiseOverlays(CallbackInfo ci) {
        if (this.swiftdraw$batchable()) {
            this.pose.translate(0F, 0F, 200F);
        }
    }

    @WrapWithCondition(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private boolean swiftdraw$skipVanillaRaise(PoseStack poseStack, float x, float y, float z) {
        return !this.swiftdraw$batchable();
    }
}
