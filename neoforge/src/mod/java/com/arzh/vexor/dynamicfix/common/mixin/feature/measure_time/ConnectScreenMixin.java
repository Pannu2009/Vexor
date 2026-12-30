package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import com.arzh.vexor.dynamicfix.DynamicFixClient;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.gui.screens.ConnectScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stamps the moment a server connection starts, for the world-load timer. */
@Mixin(ConnectScreen.class)
@ClientOnlyMixin
public class ConnectScreenMixin {

    @Inject(method = "connect", at = @At("HEAD"))
    private void dynamicfix$stampConnectStart(CallbackInfo ci) {
        DynamicFixClient.worldLoadStartTime = System.nanoTime();
    }
}
