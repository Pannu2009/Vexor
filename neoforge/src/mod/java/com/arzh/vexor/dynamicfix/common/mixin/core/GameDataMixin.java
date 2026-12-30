package com.arzh.vexor.dynamicfix.common.mixin.core;

import com.arzh.vexor.dynamicfix.neoforge.init.DynamicFixForge;
import net.neoforged.neoforge.registries.GameData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Flags completion of the registry event phase for later startup checks. */
@Mixin(value = GameData.class, remap = false)
public class GameDataMixin {
    @Inject(method = "postRegisterEvents", at = @At("RETURN"))
    private static void dynamicfix$noteRegistryEventsPosted(CallbackInfo ci) {
        DynamicFixForge.registryEventsFired = true;
    }
}
