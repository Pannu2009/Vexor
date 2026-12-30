package com.arzh.vexor.memoryfix.fastmap;

import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public class CompactFastMapKey<T extends Comparable<T>> extends FastMapKey<T> {
    private final int stride;

    CompactFastMapKey(Property<T> property, int mapFactor) {
        super(property);
        this.stride = mapFactor;
    }

    @Override
    @Nullable
    public T getValue(int mapIndex) {
        return valueAtIndex((mapIndex / stride) % numValues());
    }

    @Override
    public int replaceIn(int mapIndex, Comparable<?> newValue) {
        int index = indexOfValue(newValue);
        if (!isUsableIndex(index)) {
            return -1;
        }
        int block = stride * numValues();
        int below = mapIndex % stride;
        int above = mapIndex - (mapIndex % block);
        return above + index * stride + below;
    }

    @Override
    public int toPartialMapIndex(Comparable<?> value) {
        return stride * indexOfValue(value);
    }

    @Override
    public int getFactorToNext() {
        return numValues();
    }
}
