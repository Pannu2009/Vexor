package com.arzh.vexor.dynamicfix.duck.suspend_integrated_server_during_load;

import com.arzh.vexor.dynamicfix.DynamicFix;
import net.minecraft.resources.ResourceLocation;

/**
 * Implemented on the integrated server: it stays suspended during load until
 * the client signals, through the sentinel payload, that it has finished.
 */
public interface IDeferrableIntegratedServer {
    ResourceLocation CLIENT_LOAD_SENTINEL =
            ResourceLocation.fromNamespaceAndPath(DynamicFix.MODID, "mark_client_load_finished");

    void dynamicfix$markClientLoadFinished();
}
