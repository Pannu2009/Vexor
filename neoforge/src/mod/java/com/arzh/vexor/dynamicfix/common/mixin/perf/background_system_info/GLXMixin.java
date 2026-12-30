package com.arzh.vexor.dynamicfix.common.mixin.perf.background_system_info;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.util.SharedSystemInfo;
import com.mojang.blaze3d.platform.GLX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import oshi.SystemInfo;

/**
 * Reuses one shared OSHI system-info instance for GL initialisation instead
 * of constructing a fresh (expensive) one.
 */
@Mixin(GLX.class)
@ClientOnlyMixin
public class GLXMixin {

    @Redirect(method = "_init", at = @At(value = "NEW", target = "oshi/SystemInfo", remap = false))
    private static SystemInfo vexor$sharedSystemInfo() {
        return SharedSystemInfo.get();
    }
}
