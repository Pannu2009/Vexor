package com.arzh.vexor.dynamicfix.common.mixin.perf.datapack_reload_exceptions;

import net.minecraft.world.item.crafting.RecipeManager;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Recipe parse failures are logged with the exception object, which makes
 * the logger render a full stack trace for every bad recipe on every
 * datapack reload. Logging the exception's text instead keeps the same
 * information at a fraction of the cost.
 */
@Mixin(value = RecipeManager.class, priority = 2000)
public class RecipeManagerMixin {

    @Redirect(
            method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/slf4j/Logger;error(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V",
                    remap = false),
            require = 0)
    private void dynamicfix$logWithoutStackTrace(Logger logger, String message, Object location, Object error) {
        logger.error(message + ": {}", location, error.toString());
    }
}
