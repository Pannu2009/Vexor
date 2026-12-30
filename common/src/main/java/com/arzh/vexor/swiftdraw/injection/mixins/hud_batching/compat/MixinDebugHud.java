package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching.compat;

import com.arzh.vexor.swiftdraw.feature.core.BatchableBufferSource;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DebugScreenOverlay.class, priority = 1500)
public abstract class MixinDebugHud {

    // The debug overlay must end up on top: push its two layers out now.
    @Inject(method = "render", at = @At("RETURN"))
    private void swiftdraw$debugOnTop(GuiGraphics graphics, CallbackInfo ci) {
        if (graphics.bufferSource instanceof BatchableBufferSource batchable) {
            batchable.drawDirect(RenderType.gui());
            batchable.drawDirect(RenderType.guiOverlay());
        }
    }
}
