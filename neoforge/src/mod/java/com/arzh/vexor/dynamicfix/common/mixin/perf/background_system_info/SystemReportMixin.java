package com.arzh.vexor.dynamicfix.common.mixin.perf.background_system_info;

import com.arzh.vexor.dynamicfix.util.SharedSystemInfo;
import net.minecraft.SystemReport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import oshi.SystemInfo;

/**
 * Reuses one shared OSHI system-info instance when building a system report
 * instead of constructing a fresh (expensive) one each time.
 */
@Mixin(SystemReport.class)
public class SystemReportMixin {

    @Redirect(method = "*", at = @At(value = "NEW", target = "oshi/SystemInfo", remap = false), require = 1)
    private SystemInfo vexor$sharedSystemInfo() {
        return SharedSystemInfo.get();
    }
}
