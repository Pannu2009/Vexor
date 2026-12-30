package com.arzh.vexor.dynamicfix.common.mixin.perf.dedicated_reload_executor;

import com.arzh.vexor.dynamicfix.DynamicFix;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.Executor;

/** Routes server resource reloads onto a dedicated executor. */
@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {

    @ModifyArg(method = "*",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/ReloadableServerResources;loadResources(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/core/LayeredRegistryAccess;Lnet/minecraft/world/flag/FeatureFlagSet;Lnet/minecraft/commands/Commands$CommandSelection;ILjava/util/concurrent/Executor;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
            index = 5)
    private Executor dynamicfix$reloadExecutor(Executor asyncExecutor) {
        return DynamicFix.resourceReloadExecutor();
    }
}
