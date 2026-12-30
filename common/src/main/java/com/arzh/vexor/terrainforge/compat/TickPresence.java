package com.arzh.vexor.terrainforge.compat;

import com.arzh.vexor.terrainforge.util.ModPresence;

public final class TickPresence {
	private static final String[] TICK_FAMILY_IDS = {"vexor", "canary", "radium"};

	private TickPresence() {
	}

	public static boolean tickFamilyPresent() {
		for (String modId : TICK_FAMILY_IDS) {
			if (ModPresence.isPresent(modId)) {
				return true;
			}
		}
		return false;
	}
}
