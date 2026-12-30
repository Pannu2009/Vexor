package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LayeredDraw.class)
public abstract class MixinLayeredDrawer {

    // Each HUD layer is its own batch boundary.
    @Inject(method = "renderInner", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/LayeredDraw$Layer;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
    private void swiftdraw$flushLayer(GuiGraphics graphics, DeltaTracker tickCounter, CallbackInfo ci) {
        if (SwiftDraw.runtimeConfig.hud_batching) {
            graphics.flush();
        }
    }
}
