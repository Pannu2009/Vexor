package com.arzh.vexor.swiftdraw.injection.mixins.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.core.BufferAllocatorPool;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = DebugScreenOverlay.class, priority = 9999)
public abstract class MixinDebugHud {

    @Inject(method = "getSystemInformation", at = @At("RETURN"))
    private void swiftdraw$addPoolLines(CallbackInfoReturnable<List<String>> cir) {
        if (SwiftDraw.config.dont_add_info_into_debug_hud) {
            return;
        }
        List<String> lines = cir.getReturnValue();
        lines.add("");
        lines.add("vexor " + SwiftDraw.VERSION);
        lines.add("Buffer Pool: " + BufferAllocatorPool.getSize());
    }
}
