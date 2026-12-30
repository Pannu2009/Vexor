package com.arzh.vexor.dynamicfix.common.mixin.perf.dedicated_reload_executor;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.Executor;

/**
 * World creation and pack reconfiguration both hand their background work to
 * the dedicated reload executor instead of the shared pool, so a long reload
 * cannot starve unrelated tasks (or the other way round).
 */
@Mixin(CreateWorldScreen.class)
@ClientOnlyMixin
public class CreateWorldScreenMixin {
    private static final String WORLD_LOADER_LOAD =
            "Lnet/minecraft/server/WorldLoader;load(Lnet/minecraft/server/WorldLoader$InitConfig;"
                    + "Lnet/minecraft/server/WorldLoader$WorldDataSupplier;"
                    + "Lnet/minecraft/server/WorldLoader$ResultFactory;"
                    + "Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;)"
                    + "Ljava/util/concurrent/CompletableFuture;";

    @ModifyArg(method = "applyNewPackConfig",
            at = @At(value = "INVOKE", target = WORLD_LOADER_LOAD), index = 3)
    private Executor dynamicfix$reloadExecutorForPackChange(Executor supplied) {
        return DynamicFix.resourceReloadExecutor();
    }

    @ModifyArg(method = "openFresh",
            at = @At(value = "INVOKE", target = WORLD_LOADER_LOAD), index = 3)
    private static Executor dynamicfix$reloadExecutorForCreation(Executor supplied) {
        return DynamicFix.resourceReloadExecutor();
    }
}
