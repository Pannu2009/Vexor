package com.arzh.vexor.terrainforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

public final class TerrainForgeInit {
	private TerrainForgeInit() {
	}

	public static void init(IEventBus bus, ModContainer modContainer) {
		TerrainForge.initialize();
	}
}
