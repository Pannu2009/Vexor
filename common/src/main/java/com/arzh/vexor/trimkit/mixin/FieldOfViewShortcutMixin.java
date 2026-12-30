package com.arzh.vexor.trimkit.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * When the player has scaled FOV effects to zero, the modifier is a constant
 * apart from the spyglass zoom, so the vanilla maths can be bypassed.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class FieldOfViewShortcutMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("HEAD"), cancellable = true)
    private void trimkit$constantModifier(CallbackInfoReturnable<Float> cir) {
        Options options = Minecraft.getInstance().options;
        if (options.fovEffectScale().get() != 0.0D) {
            return;
        }
        AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
        boolean spyglassZoom = player.isUsingItem()
                && options.getCameraType().isFirstPerson()
                && player.isScoping();
        cir.setReturnValue(spyglassZoom ? 0.1F : 1.0F);
    }
}
