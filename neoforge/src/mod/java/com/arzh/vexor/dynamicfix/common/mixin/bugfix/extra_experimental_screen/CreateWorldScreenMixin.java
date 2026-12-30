package com.arzh.vexor.dynamicfix.common.mixin.bugfix.extra_experimental_screen;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.serialization.Lifecycle;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@ClientOnlyMixin
@Mixin(CreateWorldScreen.class)
public class CreateWorldScreenMixin {
    // Creating the world is itself the confirmation, so record it on the
    // level data instead of asking again the next time the world opens.
    @ModifyArg(
            method = "createNewWorld",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/worldselection/WorldOpenFlows;createLevelFromExistingSettings(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;Lnet/minecraft/server/ReloadableServerResources;Lnet/minecraft/core/LayeredRegistryAccess;Lnet/minecraft/world/level/storage/WorldData;)V"),
            index = 3)
    private WorldData dynamicfix$confirmExperimentalSettings(WorldData worldData) {
        boolean experimental = worldData.worldGenSettingsLifecycle() != Lifecycle.stable();
        if (experimental && worldData instanceof PrimaryLevelData primaryData) {
            primaryData.withConfirmedWarning(true);
        }
        return worldData;
    }
}
