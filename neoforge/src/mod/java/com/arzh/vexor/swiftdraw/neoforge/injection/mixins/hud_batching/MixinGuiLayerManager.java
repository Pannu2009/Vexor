package com.arzh.vexor.swiftdraw.neoforge.injection.mixins.hud_batching;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.gui.GuiLayerManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnstableApiUsage")
@Mixin(GuiLayerManager.class)
public abstract class MixinGuiLayerManager {

    // NeoForge fires a render event per layer; flush after it so event
    // listeners' drawing cannot reorder against the layer batch.
    @Inject(
        method = "renderInner",
        at = @At(value = "INVOKE", target = "Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;", shift = At.Shift.AFTER, remap = false),
        slice = @Slice(
            from = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/LayeredDraw$Layer;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V")
        )
    )
    private void swiftdraw$flushAfterLayerEvent(GuiGraphics graphics, DeltaTracker tickCounter, CallbackInfo ci) {
        if (SwiftDraw.runtimeConfig.hud_batching) {
            graphics.flush();
        }
    }
}
