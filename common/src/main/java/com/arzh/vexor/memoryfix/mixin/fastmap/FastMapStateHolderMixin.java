package com.arzh.vexor.memoryfix.mixin.fastmap;

import com.arzh.vexor.memoryfix.ducks.FastMapStateHolder;
import com.arzh.vexor.memoryfix.fastmap.FastMap;
import com.arzh.vexor.memoryfix.impl.StateHolderImpl;
import com.google.common.collect.Table;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;

@Mixin(StateHolder.class)
public abstract class FastMapStateHolderMixin<O, S> implements FastMapStateHolder<S> {
    @Mutable
    @Shadow
    @Final
    private Reference2ObjectArrayMap<Property<?>, Comparable<?>> values;

    @Shadow
    private Table<Property<?>, Comparable<?>, S> neighbours;

    @Unique
    private int memoryfix$stateIndex;

    @Unique
    private FastMap<S> memoryfix$stateMap;

    @Redirect(
            method = {"setValue", "trySetValue"},
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/google/common/collect/Table;get(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
                    remap = false
            )
    )
    public Object getNeighborFromFastMap(Table<?, ?, ?> ignore, Object rowKey, Object columnKey) {
        return memoryfix$stateMap.with(memoryfix$stateIndex, (Property<?>) rowKey, columnKey);
    }

    /**
     * @author MemoryFix
     * @reason Neighbour lookup is served by the shared fast map instead of a per-state table.
     */
    @Overwrite
    public void populateNeighbours(Map<Map<Property<?>, Comparable<?>>, S> states) {
        StateHolderImpl.populateNeighbors(states, this);
    }

    @Override
    public FastMap<S> getStateMap() {
        return memoryfix$stateMap;
    }

    @Override
    public void setStateMap(FastMap<S> newValue) {
        this.memoryfix$stateMap = newValue;
    }

    @Override
    public int getStateIndex() {
        return memoryfix$stateIndex;
    }

    @Override
    public void setStateIndex(int newValue) {
        this.memoryfix$stateIndex = newValue;
    }

    @Override
    public Reference2ObjectMap<Property<?>, Comparable<?>> getVanillaPropertyMap() {
        return values;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void replacePropertyMap(Reference2ObjectMap<Property<?>, Comparable<?>> newMap) {
        this.values = (Reference2ObjectArrayMap<Property<?>, Comparable<?>>) newMap;
    }

    @Override
    public void setNeighborTable(Table<Property<?>, Comparable<?>, S> table) {
        this.neighbours = table;
    }

    @Override
    public Table<Property<?>, Comparable<?>, S> getNeighborTable() {
        return neighbours;
    }
}
