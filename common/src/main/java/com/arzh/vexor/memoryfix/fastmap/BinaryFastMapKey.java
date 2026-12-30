package com.arzh.vexor.memoryfix.fastmap;

import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public class BinaryFastMapKey<T extends Comparable<T>> extends FastMapKey<T> {
    private final int shift;
    private final int width;
    private final int fieldMask;

    public BinaryFastMapKey(Property<T> property, int mapFactor) {
        super(property);
        if (mapFactor <= 0 || (mapFactor & (mapFactor - 1)) != 0) {
            throw new IllegalArgumentException("Base factor must be a power of two: " + mapFactor);
        }
        this.shift = Integer.numberOfTrailingZeros(mapFactor);
        int slots = 1;
        while (slots < numValues()) {
            slots <<= 1;
        }
        this.width = Integer.numberOfTrailingZeros(slots);
        if (shift + width > 31) {
            throw new IllegalStateException("State index would overflow 31 bits");
        }
        this.fieldMask = slots - 1;
    }

    @Override
    @Nullable
    public T getValue(int mapIndex) {
        return valueAtIndex((mapIndex >>> shift) & fieldMask);
    }

    @Override
    public int replaceIn(int mapIndex, Comparable<?> newValue) {
        int partial = toPartialMapIndex(newValue);
        if (partial < 0) {
            return -1;
        }
        return (mapIndex & ~(fieldMask << shift)) | partial;
    }

    @Override
    public int toPartialMapIndex(Comparable<?> value) {
        int index = indexOfValue(value);
        return isUsableIndex(index) ? index << shift : -1;
    }

    @Override
    public int getFactorToNext() {
        return fieldMask + 1;
    }
}
