package com.arzh.vexor.swiftdraw.injection.mixins.screen_batching.compat;

import com.arzh.vexor.swiftdraw.feature.core.BatchableBufferSource;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatScreen.class)
public abstract class MixinChatScreen {

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/CommandSuggestions;render(Lnet/minecraft/client/gui/GuiGraphics;II)V"))
    private void swiftdraw$flushBeforeSuggestions(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (graphics.bufferSource instanceof BatchableBufferSource) {
            graphics.flush();
        }
    }
}
