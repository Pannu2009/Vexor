package com.arzh.vexor.trimkit.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.Tutorial;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The tutorial only has work to do in demo mode. */
@Mixin(Tutorial.class)
public abstract class TutorialTickGateMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void trimkit$tutorialGate(CallbackInfo ci) {
        if (!Minecraft.getInstance().isDemo()) {
            ci.cancel();
        }
    }
}
