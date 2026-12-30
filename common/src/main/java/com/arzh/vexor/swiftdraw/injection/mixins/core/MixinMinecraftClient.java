package com.arzh.vexor.swiftdraw.injection.mixins.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MixinMinecraftClient {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void swiftdraw$lateInit(CallbackInfo ci) {
        SwiftDraw.lateInit();
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void swiftdraw$worldJoined(CallbackInfo ci) {
        SwiftDraw.onWorldJoin();
    }
}
