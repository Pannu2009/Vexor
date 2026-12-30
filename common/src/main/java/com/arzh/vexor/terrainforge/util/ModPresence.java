package com.arzh.vexor.terrainforge.util;

import net.neoforged.fml.loading.LoadingModList;

public final class ModPresence {
	private ModPresence() {
	}

	public static boolean isPresent(String modId) {
		return LoadingModList.get().getModFileById(modId) != null;
	}
}
