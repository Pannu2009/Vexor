package com.arzh.vexor.ticktrim.mixin;

import com.arzh.vexor.ticktrim.TickGate;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class ServerBootMixin {

    @Inject(method = "loadLevel()V", at = @At("HEAD"))
    private void vexor$onLoadLevel(CallbackInfo ci) {
        TickGate.attachServer((MinecraftServer) (Object) this);
    }
}
