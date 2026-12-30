package com.arzh.vexor.swiftdraw.neoforge.injection.mixins.hud_batching.compat.ftbchunks;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "dev.ftb.mods.ftbchunks.client.FTBChunksClient", remap = false)
@Pseudo
public abstract class MixinFTBChunks_FTBChunksClient {

    @Inject(method = "renderHud", at = @At("HEAD"))
    private void swiftdraw$flushBeforeHud(CallbackInfo ci, @Local(argsOnly = true) GuiGraphics graphics) {
        if (SwiftDraw.runtimeConfig.hud_batching) {
            graphics.flush();
        }
    }
}
