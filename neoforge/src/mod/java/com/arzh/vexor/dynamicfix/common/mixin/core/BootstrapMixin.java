package com.arzh.vexor.dynamicfix.common.mixin.core;

import com.arzh.vexor.dynamicfix.forge.classloading.ManifestCompactor;
import com.arzh.vexor.dynamicfix.util.TimeFormatter;
import net.minecraft.server.Bootstrap;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.management.ManagementFactory;

/** Runs manifest compaction once, at the moment vanilla bootstrap begins. */
@Mixin(Bootstrap.class)
public class BootstrapMixin {
    @Shadow
    private static boolean isBootstrapped;

    @Shadow
    @Final
    private static Logger LOGGER;

    @Inject(method = "bootStrap", at = @At("HEAD"))
    private static void dynamicfix$onBootstrapStart(CallbackInfo ci) {
        if (isBootstrapped) {
            return;
        }
        long uptimeNanos = ManagementFactory.getRuntimeMXBean().getUptime() * 1_000_000L;
        LOGGER.info("vexor reached bootstrap stage ({} after launch)", TimeFormatter.formatNanos(uptimeNanos));
        ManifestCompactor.compactManifests();
    }
}
