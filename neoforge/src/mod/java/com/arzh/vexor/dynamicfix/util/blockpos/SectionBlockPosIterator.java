package com.arzh.vexor.dynamicfix.util.blockpos;

import net.minecraft.core.BlockPos;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Walks all 4096 positions of a chunk section from its base corner, reusing
 * one mutable position. Order is x fastest, then z, then y. Callers must
 * copy the position if they need to keep it.
 */
public class SectionBlockPosIterator implements Iterator<BlockPos> {
    private static final int SECTION_VOLUME = 16 * 16 * 16;

    private final BlockPos.MutableBlockPos current = new BlockPos.MutableBlockPos();
    private final int baseX;
    private final int baseY;
    private final int baseZ;
    private int nextIndex;

    public SectionBlockPosIterator(int baseX, int baseY, int baseZ) {
        this.baseX = baseX;
        this.baseY = baseY;
        this.baseZ = baseZ;
    }

    public SectionBlockPosIterator(BlockPos base) {
        this(base.getX(), base.getY(), base.getZ());
    }

    @Override
    public boolean hasNext() {
        return nextIndex < SECTION_VOLUME;
    }

    @Override
    public BlockPos next() {
        int index = nextIndex;
        if (index >= SECTION_VOLUME) {
            throw new NoSuchElementException();
        }
        nextIndex = index + 1;
        current.set(baseX + (index & 15),
                baseY + ((index >> 8) & 15),
                baseZ + ((index >> 4) & 15));
        return current;
    }
}
