package com.arzh.vexor.dynamicfix.common.mixin.bugfix.world_screen_skipped;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@ClientOnlyMixin
@Mixin(WorldSelectionList.WorldListEntry.class)
public class WorldSelectionListMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    // Deleting a world from the create-world flow must not also run the
    // follow-up that closes that screen and drops the user elsewhere.
    @Inject(
            method = "*",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/worldselection/WorldSelectionList$WorldListEntry;doDeleteWorld()V",
                    ordinal = 0,
                    shift = At.Shift.AFTER),
            cancellable = true)
    private void dynamicfix$stayOnCreateScreen(CallbackInfo callback) {
        boolean creatingWorld = this.minecraft.screen instanceof CreateWorldScreen;
        if (creatingWorld) {
            callback.cancel();
        }
    }
}
