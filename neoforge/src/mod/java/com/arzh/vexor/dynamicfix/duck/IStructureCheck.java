package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;

/** Receives the structure state used for placement checks. */
public interface IStructureCheck {

    void dynamicfix$setStructureState(ChunkGeneratorStructureState state);
}
