package com.arzh.vexor.dynamicfix.duck.release_protochunks;

import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;

/** A chunk holder whose proto-chunk futures can be dropped to release memory. */
public interface IClearableChunkHolder {
    /** Ticket levels at or above this are far enough from FULL to drop proto-chunks. */
    int LOWEST_DROPPABLE_TICKET_LEVEL = ChunkLevel.byStatus(FullChunkStatus.FULL) + 2;

    void dynamicfix$resetProtoChunkFutures();
}
