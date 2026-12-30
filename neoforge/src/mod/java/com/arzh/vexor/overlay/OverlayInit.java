package com.arzh.vexor.overlay;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;


public final class OverlayInit {
    private OverlayInit() {
    }

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(VexorOverlay::onRegisterGuiLayers);
        NeoForge.EVENT_BUS.addListener(VexorOverlay::onClientTickPost);
        NeoForge.EVENT_BUS.addListener(OverlayCommands::onRegisterClientCommands);
    }
}
