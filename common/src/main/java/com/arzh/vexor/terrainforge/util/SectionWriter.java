package com.arzh.vexor.terrainforge.util;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class SectionWriter {
	private SectionWriter() {
	}

	public static BlockState writeDirect(LevelChunkSection section, int x, int y, int z,
			BlockState state, boolean maintainCounters) {
		if (maintainCounters) {
			section.nonEmptyBlockCount++;
			if (!state.getFluidState().isEmpty()) {
				section.tickingFluidCount++;
			}
			if (state.isRandomlyTicking()) {
				section.tickingBlockCount++;
			}
		}
		int paletteId = section.states.data.palette.idFor(state);
		section.states.data.storage().set(section.states.strategy.getIndex(x, y, z), paletteId);
		return state;
	}
}
