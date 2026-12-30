package com.arzh.vexor.trimkit.mixin;

import com.arzh.vexor.trimkit.TrimSettings;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional suppression of toast popups. */
@Mixin(ToastComponent.class)
public abstract class ToastGateMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void trimkit$toastGate(Toast toast, CallbackInfo ci) {
        if (TrimSettings.look().hideToasts) {
            ci.cancel();
        }
    }
}
