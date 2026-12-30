package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching.compat.xaerominimap;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "xaero.common.events.ClientEvents", remap = false)
@Pseudo
public abstract class MixinXaerosMinimap_ClientEvents {

    // This minimap draws outside the batch; flush so order stays right.
    @Inject(method = "handleRenderGameOverlayEventPre", at = @At("HEAD"))
    private void swiftdraw$flushBeforeMinimap(CallbackInfo ci, @Local(argsOnly = true) GuiGraphics graphics) {
        if (SwiftDraw.runtimeConfig.hud_batching) {
            graphics.flush();
        }
    }
}
