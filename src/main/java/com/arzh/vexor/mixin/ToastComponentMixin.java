package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hide popups/toasts toggle. Both queueing and rendering are skipped so the
 * queue cannot fill up behind a hidden renderer; toasts shown while the
 * toggle is on are dropped, which is the point of the toggle.
 */
@Mixin(ToastComponent.class)
public abstract class ToastComponentMixin {
    @Inject(method = "addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$hidePopupQueue(Toast toast, CallbackInfo ci) {
        if (VexorConfig.moduleAllowed("popups-weather") && VexorConfig.hidePopups) ci.cancel();
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$hidePopupRender(GuiGraphics guiGraphics, CallbackInfo ci) {
        if (VexorConfig.moduleAllowed("popups-weather") && VexorConfig.hidePopups) ci.cancel();
    }
}
