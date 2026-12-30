package com.arzh.vexor.dynamicfix.common.mixin.perf.state_definition_construct;

import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import com.arzh.vexor.dynamicfix.blockstate.FakeStateMap;
import com.google.common.collect.ImmutableSortedMap;
import java.util.Map;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * State lookup tables become flat array-backed maps sized by the total state
 * count. Only worthwhile alongside the companion state compaction, hence the
 * mod requirement.
 */
@Mixin(StateDefinition.class)
@RequiresMod("vexor")
public class StateDefinitionMixin<O, S extends StateHolder<O, S>> {
    @Shadow
    @Final
    private ImmutableSortedMap<String, Property<?>> propertiesByName;

    @ModifyVariable(method = "<init>", at = @At(value = "STORE", ordinal = 0), ordinal = 1, index = 8)
    private Map<Map<Property<?>, Comparable<?>>, S> dynamicfix$arrayBackedStates(
            Map<Map<Property<?>, Comparable<?>>, S> original) {
        int stateCount = 1;
        for (Property<?> property : this.propertiesByName.values()) {
            stateCount *= property.getPossibleValues().size();
        }
        return new FakeStateMap<>(stateCount);
    }
}
