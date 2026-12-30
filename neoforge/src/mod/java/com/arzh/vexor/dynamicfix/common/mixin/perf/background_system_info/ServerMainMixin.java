package com.arzh.vexor.dynamicfix.common.mixin.perf.background_system_info;

import com.arzh.vexor.dynamicfix.util.BackgroundCrashReportPreload;
import net.minecraft.server.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Moves the dedicated server crash-report preload (system information gathering) onto a
 * background thread, then waits for it just before bootstrap validation, so
 * startup no longer blocks on it up front.
 */
@Mixin(Main.class)
public class ServerMainMixin {

    @Redirect(method = "main",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/CrashReport;preload()V"))
    private static void vexor$preloadInBackground() {
        BackgroundCrashReportPreload.start();
    }

    @Inject(method = "main",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/Bootstrap;validate()V"))
    private static void vexor$awaitPreload(CallbackInfo ci) {
        BackgroundCrashReportPreload.join();
    }
}
