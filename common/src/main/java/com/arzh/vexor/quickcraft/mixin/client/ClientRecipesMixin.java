package com.arzh.vexor.quickcraft.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.arzh.vexor.quickcraft.ParallelRecipeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.world.item.crafting.RecipeManager;

/** Swaps the client's recipe manager for the parallel one at construction. */
@Mixin(value = ClientPacketListener.class, remap = false)
public class ClientRecipesMixin {

    @Shadow
    private RegistryAccess.Frozen registryAccess;

    @Shadow
    @Mutable
    private RecipeManager recipeManager;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void quickcraft$installParallelManager(Minecraft minecraft, Connection connection,
                                                   CommonListenerCookie cookie, CallbackInfo ci) {
        this.recipeManager = new ParallelRecipeManager(this.registryAccess);
    }
}
