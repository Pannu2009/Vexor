package com.arzh.vexor.dynamicfix.blockstate;

import com.arzh.vexor.dynamicfix.duck.IBlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Drops the derived-value cache of every registered block state. */
public class BlockStateCacheHandler {

    public static void invalidateCache() {
        // Serialise against code that populates state caches under the same monitor.
        synchronized (BlockBehaviour.BlockStateBase.class) {
            Block.BLOCK_STATE_REGISTRY.forEach(state -> ((IBlockState) state).clearCache());
        }
    }
}
