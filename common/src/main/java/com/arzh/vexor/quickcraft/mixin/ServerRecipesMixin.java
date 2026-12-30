package com.arzh.vexor.quickcraft.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.arzh.vexor.quickcraft.ParallelRecipeManager;
import net.minecraft.commands.Commands;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.crafting.RecipeManager;

/** Swaps the server's recipe manager for the parallel one at construction. */
@Mixin(value = ReloadableServerResources.class, remap = false, priority = 500)
public class ServerRecipesMixin {

    @Shadow
    @Mutable
    private RecipeManager recipes;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void quickcraft$installParallelManager(RegistryAccess.Frozen registryAccess,
                                                   FeatureFlagSet enabledFeatures,
                                                   Commands.CommandSelection commandSelection,
                                                   int functionCompilationLevel,
                                                   CallbackInfo ci) {
        this.recipes = new ParallelRecipeManager(registryAccess);
    }
}
