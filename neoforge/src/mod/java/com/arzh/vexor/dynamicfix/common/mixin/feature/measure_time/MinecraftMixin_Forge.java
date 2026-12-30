package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import com.arzh.vexor.dynamicfix.DynamicFixClient;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stamps the start of a world load so its duration can be reported later. */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public class MinecraftMixin_Forge {

    @Inject(method = "doWorldLoad", at = @At("HEAD"))
    private void dynamicfix$stampLoadStart(CallbackInfo ci) {
        DynamicFixClient.worldLoadStartTime = System.nanoTime();
    }
}
