package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.batching.BatchingBuffers;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private void swiftdraw$batchHud(Gui gui, GuiGraphics graphics, DeltaTracker tickCounter, Operation<Void> original) {
        if (!SwiftDraw.runtimeConfig.hud_batching) {
            original.call(gui, graphics, tickCounter);
            return;
        }
        BatchingBuffers.runBatched(graphics, () -> original.call(gui, graphics, tickCounter));
    }
}
