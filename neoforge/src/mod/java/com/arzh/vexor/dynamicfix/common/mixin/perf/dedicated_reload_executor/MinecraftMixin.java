package com.arzh.vexor.dynamicfix.common.mixin.perf.dedicated_reload_executor;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import java.util.concurrent.ExecutorService;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Resource reloads run on a dedicated pool instead of the shared background one. */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public class MinecraftMixin {
    @Redirect(method = {"<init>",
            "reloadResourcePacks(ZLnet/minecraft/client/Minecraft$GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;"},
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/Util;backgroundExecutor()Ljava/util/concurrent/ExecutorService;",
                    ordinal = 0))
    private ExecutorService dynamicfix$reloadPool() {
        return DynamicFix.resourceReloadExecutor();
    }
}
