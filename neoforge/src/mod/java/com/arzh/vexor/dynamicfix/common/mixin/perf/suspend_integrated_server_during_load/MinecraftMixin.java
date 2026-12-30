package com.arzh.vexor.dynamicfix.common.mixin.perf.suspend_integrated_server_during_load;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Parks the client thread briefly while waiting on world load instead of spinning. */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public class MinecraftMixin {
    @Redirect(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V"))
    private void dynamicfix$parkWhileLoading() {
        try {
            Thread.sleep(16L);
        } catch (InterruptedException ignored) {
            // Waking early is harmless; the load loop re-checks its condition.
        }
    }
}
