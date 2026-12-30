package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import net.minecraft.server.Bootstrap;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Logs how long vanilla bootstrap takes, measured from the moment the
 * bootstrapped flag is first raised until {@code bootStrap()} returns.
 */
@Mixin(Bootstrap.class)
public class BootstrapMixin {
    @Shadow
    @Final
    private static Logger LOGGER;

    private static long vexor$bootstrapStartNanos = -1L;

    @Inject(method = "bootStrap",
            at = @At(value = "FIELD", opcode = Opcodes.PUTSTATIC,
                    target = "Lnet/minecraft/server/Bootstrap;isBootstrapped:Z", ordinal = 0))
    private static void vexor$markBootstrapStart(CallbackInfo ci) {
        vexor$bootstrapStartNanos = System.nanoTime();
    }

    @Inject(method = "bootStrap", at = @At("RETURN"))
    private static void vexor$reportBootstrapTime(CallbackInfo ci) {
        if (vexor$bootstrapStartNanos < 0L) {
            return;
        }
        long elapsedMillis = (System.nanoTime() - vexor$bootstrapStartNanos) / 1_000_000L;
        vexor$bootstrapStartNanos = -1L;
        LOGGER.info("Vanilla bootstrap took {} milliseconds", elapsedMillis);
    }
}
