package com.arzh.vexor.ticktrim.mixin.client;

import com.arzh.vexor.ticktrim.TickGate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(DebugScreenOverlay.class)
public abstract class DebugOverlayMixin {

    @Inject(method = "getGameInformation", at = @At("RETURN"))
    private void vexor$appendStats(CallbackInfoReturnable<List<String>> cir) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        TickGate.LevelState state = TickGate.INSTANCE.stateFor(level);
        if (state != null) {
            cir.getReturnValue().add("[IO] " + state.describe());
        }
    }
}
