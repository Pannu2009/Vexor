package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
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
    private static boolean vexor$observed;
    @Inject(method = "addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$hidePopupQueue(Toast toast, CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("ToastComponentMixin");
        }
        if (VexorConfig.moduleAllowed("popups-weather") && VexorConfig.hidePopups) ci.cancel();
    }

}
