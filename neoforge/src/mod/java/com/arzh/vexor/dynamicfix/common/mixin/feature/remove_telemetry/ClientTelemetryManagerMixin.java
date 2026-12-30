package com.arzh.vexor.dynamicfix.common.mixin.feature.remove_telemetry;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.telemetry.ClientTelemetryManager;
import net.minecraft.client.telemetry.TelemetryEventSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hands back the disabled telemetry sender instead of a live one, so no
 * telemetry events are ever dispatched. Raised priority keeps this ahead of
 * any other hook on the same factory method.
 */
@Mixin(value = ClientTelemetryManager.class, priority = 1500)
@ClientOnlyMixin
public class ClientTelemetryManagerMixin {

    @Inject(method = "createEventSender", at = @At("HEAD"), cancellable = true)
    private void vexor$disableTelemetry(CallbackInfoReturnable<TelemetryEventSender> cir) {
        cir.setReturnValue(TelemetryEventSender.DISABLED);
    }
}
