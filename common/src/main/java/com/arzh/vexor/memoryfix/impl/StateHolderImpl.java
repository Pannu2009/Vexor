package com.arzh.vexor.memoryfix.impl;

import com.arzh.vexor.memoryfix.ducks.FastMapStateHolder;
import com.arzh.vexor.memoryfix.fastmap.FastMap;
import com.arzh.vexor.memoryfix.fastmap.table.CrashNeighborTable;
import com.arzh.vexor.memoryfix.fastmap.table.FastmapNeighborTable;
import com.arzh.vexor.memoryfix.mixin.config.MemoryFixConfig;
import com.google.common.collect.ImmutableTable;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMaps;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Map;

public final class StateHolderImpl {
    public static final ThreadLocal<Map<Map<Property<?>, Comparable<?>>, ?>> LAST_STATE_MAP =
            new ThreadLocal<>();
    public static final ThreadLocal<FastMap<?>> LAST_FAST_STATE_MAP = new ThreadLocal<>();

    private StateHolderImpl() {
    }

    @SuppressWarnings("unchecked")
    public static <S> void populateNeighbors(
            Map<Map<Property<?>, Comparable<?>>, S> states, FastMapStateHolder<S> holder) {
        if (states.size() == 1) {
            holder.setNeighborTable(ImmutableTable.of());
            holder.replacePropertyMap(Reference2ObjectMaps.emptyMap());
            return;
        }
        if (holder.getNeighborTable() != null) {
            throw new IllegalStateException();
        }
        FastMap<S> shared;
        if (states == LAST_STATE_MAP.get()) {
            shared = (FastMap<S>) LAST_FAST_STATE_MAP.get();
        } else {
            shared = new FastMap<>(holder.getVanillaPropertyMap().keySet(), states,
                    MemoryFixConfig.COMPACT_FAST_MAP.isEnabled());
            LAST_STATE_MAP.set(states);
            LAST_FAST_STATE_MAP.set(shared);
        }
        holder.setStateMap(shared);
        holder.setStateIndex(shared.getIndexOf(holder.getVanillaPropertyMap()));
        if (MemoryFixConfig.PROPERTY_MAP.isEnabled()) {
            holder.replacePropertyMap(new FastMapEntryMap(holder));
        }
        holder.setNeighborTable(MemoryFixConfig.POPULATE_NEIGHBOR_TABLE.isEnabled()
                ? new FastmapNeighborTable<>(holder)
                : CrashNeighborTable.getInstance());
    }
}
