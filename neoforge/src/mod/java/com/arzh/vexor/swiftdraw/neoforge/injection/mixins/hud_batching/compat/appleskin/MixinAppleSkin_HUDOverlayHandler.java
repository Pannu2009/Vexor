package com.arzh.vexor.swiftdraw.neoforge.injection.mixins.hud_batching.compat.appleskin;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "squeek.appleskin.client.HUDOverlayHandler", remap = false)
@Pseudo
public abstract class MixinAppleSkin_HUDOverlayHandler {

    @Inject(method = "drawExhaustionOverlay(FLnet/minecraft/world/entity/player/Player;Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("RETURN"), remap = true)
    private static void swiftdraw$flushAfterOverlay(CallbackInfo ci, @Local(argsOnly = true) GuiGraphics graphics) {
        if (SwiftDraw.runtimeConfig.hud_batching) {
            graphics.flush();
        }
    }
}
