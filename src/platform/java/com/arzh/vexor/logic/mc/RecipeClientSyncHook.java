package com.arzh.vexor.logic.mc;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client-only: when the server syncs recipes to this client (join, or a
 * datapack reload pushed to clients), drop cached lookups. Kept in its own
 * class so common code never references a client event type; register only
 * on the physical client (e.g. from the client entrypoint, guarded by dist).
 *
 * <p>Compile status: UNVERIFIED (no MC jars in tree). VERIFY points in
 * lanes/lane11/REPORT.md. Own code.
 */
@OnlyIn(Dist.CLIENT)
public final class RecipeClientSyncHook {

    private static boolean registered;

    private RecipeClientSyncHook() {}

    public static synchronized void register() {
        if (registered) return;
        NeoForge.EVENT_BUS.addListener(RecipeClientSyncHook::onRecipesUpdated);
        registered = true;
    }

    private static void onRecipesUpdated(RecipesUpdatedEvent event) {
        RecipeLookupWiring.onClientRecipesSynced();
    }
}
