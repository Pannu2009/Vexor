package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import com.arzh.vexor.dynamicfix.DynamicFixClient;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds launch/world-load timing hooks in the client entrypoint. */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public class MinecraftMixin {
    @Shadow
    @Nullable
    public Overlay overlay;

    @Inject(method = "tick", at = @At("HEAD"))
    private void dynamicfix$noteFirstUnobscuredTick(CallbackInfo ci) {
        // The loading overlay disappearing marks the end of game launch.
        if (this.overlay == null && DynamicFixClient.INSTANCE != null) {
            DynamicFixClient.INSTANCE.onGameLaunchFinish();
        }
    }

    @Inject(method = "doWorldLoad", at = @At("HEAD"))
    private void dynamicfix$stampWorldLoadStart(CallbackInfo ci) {
        DynamicFixClient.worldLoadStartTime = System.nanoTime();
    }
}
