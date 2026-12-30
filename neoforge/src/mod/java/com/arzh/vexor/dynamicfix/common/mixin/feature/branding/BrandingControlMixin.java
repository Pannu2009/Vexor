package com.arzh.vexor.dynamicfix.common.mixin.feature.branding;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.google.common.collect.ImmutableList;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.internal.BrandingControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = BrandingControl.class, remap = false, priority = 1100)
public class BrandingControlMixin {
    @Inject(method = "computeBranding",
            at = @At(value = "INVOKE", target = "Lnet/neoforged/fml/ModList;get()Lnet/neoforged/fml/ModList;"),
            locals = LocalCapture.CAPTURE_FAILHARD, require = 0)
    private static void dynamicfix$appendBranding(CallbackInfo callback,
                                                  ImmutableList.Builder<String> lines) {
        ModList.get().getModContainerById(DynamicFix.MODID).ifPresent(container ->
                lines.add("vexor " + container.getModInfo().getVersion()));
    }
}
