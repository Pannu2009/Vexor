package com.arzh.vexor.memoryfix.fastmap;

import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public abstract class FastMapKey<T extends Comparable<T>> {
    private final PropertyIndexer<T> indexer;

    protected FastMapKey(Property<T> property) {
        this.indexer = PropertyIndexer.makeIndexer(property);
    }

    @Nullable
    public abstract T getValue(int mapIndex);

    abstract int replaceIn(int mapIndex, Comparable<?> newValue);

    abstract int toPartialMapIndex(Comparable<?> value);

    abstract int getFactorToNext();

    public final int numValues() {
        return indexer.numValues();
    }

    public final Property<T> getProperty() {
        return indexer.getProperty();
    }

    protected final int indexOfValue(Comparable<?> value) {
        return value == null ? -1 : indexer.toIndex(value);
    }

    protected final boolean isUsableIndex(int index) {
        return index >= 0 && index < numValues();
    }

    @Nullable
    protected final T valueAtIndex(int index) {
        return indexer.byIndex(index);
    }
}
