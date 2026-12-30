package com.arzh.vexor.memoryfix.fastmap.table;

import com.google.common.collect.Table;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class NeighborTableBase<S> implements Table<Property<?>, Comparable<?>, S> {
    protected static final String ISSUES_URL = "https://github.com/malte0811/vexor/issues";

    @Override
    public final void clear() {
        throw modificationError();
    }

    @Override
    public final S put(@NotNull Property<?> rowKey, @NotNull Comparable<?> columnKey, @NotNull S value) {
        throw modificationError();
    }

    @Override
    public final void putAll(@NotNull Table<? extends Property<?>, ? extends Comparable<?>, ? extends S> table) {
        throw modificationError();
    }

    @Override
    public final S remove(@Nullable Object rowKey, @Nullable Object columnKey) {
        throw modificationError();
    }

    private static UnsupportedOperationException modificationError() {
        return new UnsupportedOperationException(
                "A mod tried to modify the state neighbor table directly. Please report this at " + ISSUES_URL);
    }
}
