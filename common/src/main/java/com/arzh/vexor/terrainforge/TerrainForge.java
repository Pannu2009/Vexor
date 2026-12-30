package com.arzh.vexor.terrainforge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TerrainForge {
	public static final String MODULE_ID = "terrainforge";
	public static final Logger LOGGER = LoggerFactory.getLogger(MODULE_ID);

	private TerrainForge() {
	}

	public static void initialize() {
		LOGGER.info("Loading vexor.");
	}
}
