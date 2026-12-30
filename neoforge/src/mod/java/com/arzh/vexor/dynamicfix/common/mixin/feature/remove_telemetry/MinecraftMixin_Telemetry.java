package com.arzh.vexor.dynamicfix.common.mixin.feature.remove_telemetry;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports telemetry as not allowed, whatever the account or options say, so
 * callers gating on this check never start collecting events.
 */
@Mixin(value = Minecraft.class, priority = 1100)
@ClientOnlyMixin
public class MinecraftMixin_Telemetry {

    @Inject(method = "allowsTelemetry", at = @At("HEAD"), cancellable = true)
    private void vexor$telemetryNotAllowed(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(Boolean.FALSE);
    }
}
