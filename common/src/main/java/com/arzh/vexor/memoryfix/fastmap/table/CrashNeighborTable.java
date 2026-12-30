package com.arzh.vexor.memoryfix.fastmap.table;

import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

public class CrashNeighborTable<S> extends NeighborTableBase<S> {
    private static final CrashNeighborTable<?> SHARED = new CrashNeighborTable<>();

    private CrashNeighborTable() {
    }

    @SuppressWarnings("unchecked")
    public static <S> CrashNeighborTable<S> getInstance() {
        return (CrashNeighborTable<S>) SHARED;
    }

    @Override
    public boolean contains(@Nullable Object rowKey, @Nullable Object columnKey) {
        throw accessError();
    }

    @Override
    public boolean containsRow(@Nullable Object rowKey) {
        throw accessError();
    }

    @Override
    public boolean containsColumn(@Nullable Object columnKey) {
        throw accessError();
    }

    @Override
    public boolean containsValue(@Nullable Object value) {
        throw accessError();
    }

    @Override
    public S get(@Nullable Object rowKey, @Nullable Object columnKey) {
        throw accessError();
    }

    @Override
    public boolean isEmpty() {
        throw accessError();
    }

    @Override
    public int size() {
        throw accessError();
    }

    @Override
    public Map<Comparable<?>, S> row(@NotNull Property<?> rowKey) {
        throw accessError();
    }

    @Override
    public Map<Property<?>, S> column(@NotNull Comparable<?> columnKey) {
        throw accessError();
    }

    @Override
    public Set<Cell<Property<?>, Comparable<?>, S>> cellSet() {
        throw accessError();
    }

    @Override
    public Set<Property<?>> rowKeySet() {
        throw accessError();
    }

    @Override
    public Set<Comparable<?>> columnKeySet() {
        throw accessError();
    }

    @Override
    public Collection<S> values() {
        throw accessError();
    }

    @Override
    public Map<Property<?>, Map<Comparable<?>, S>> rowMap() {
        throw accessError();
    }

    @Override
    public Map<Comparable<?>, Map<Property<?>, S>> columnMap() {
        throw accessError();
    }

    private static UnsupportedOperationException accessError() {
        return new UnsupportedOperationException(
                "A mod tried to access the state neighbor table directly. Please report this at " + ISSUES_URL
                        + ". As a temporary workaround you can enable \"populateNeighborTable\" in the vexor config");
    }
}
