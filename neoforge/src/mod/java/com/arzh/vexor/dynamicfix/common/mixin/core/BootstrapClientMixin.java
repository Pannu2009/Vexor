package com.arzh.vexor.dynamicfix.common.mixin.core;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.Bootstrap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@ClientOnlyMixin
@Mixin(Bootstrap.class)
public class BootstrapClientMixin {
    // Touching RenderType here forces its class initialisation onto this
    // single bootstrap thread, before parallel loading can race on it.
    // validate() is late enough that registries already exist.
    @Inject(method = "validate", at = @At("HEAD"))
    private static void dynamicfix$initialiseRenderTypes(CallbackInfo callback) {
        RenderType.solid();
    }
}
