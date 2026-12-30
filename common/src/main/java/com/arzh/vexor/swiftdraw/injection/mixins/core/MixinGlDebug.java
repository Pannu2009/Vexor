package com.arzh.vexor.swiftdraw.injection.mixins.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.mojang.blaze3d.platform.GlDebug;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GlDebug.class)
public abstract class MixinGlDebug {

    @Unique
    private static long swiftdraw$lastStackTraceAt;

    @ModifyVariable(method = "enableDebugCallback", at = @At("HEAD"), index = 1, argsOnly = true)
    private static boolean swiftdraw$forceSyncWhenDebugging(boolean sync) {
        return SwiftDraw.config.debug_only_print_additional_error_information || sync;
    }

    @Redirect(method = "printDebugLog", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;info(Ljava/lang/String;Ljava/lang/Object;)V", remap = false))
    private static void swiftdraw$maybeAttachStackTrace(Logger logger, String message, Object argument) {
        long now = System.currentTimeMillis();
        boolean throttled = now - swiftdraw$lastStackTraceAt <= 1000;
        if (!SwiftDraw.config.debug_only_print_additional_error_information || throttled) {
            logger.info(message, argument);
            return;
        }
        swiftdraw$lastStackTraceAt = now;
        logger.info(message, argument, new Exception());
    }
}
