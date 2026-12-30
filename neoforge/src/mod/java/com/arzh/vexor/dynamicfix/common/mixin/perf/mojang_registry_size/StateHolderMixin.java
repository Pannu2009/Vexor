package com.arzh.vexor.dynamicfix.common.mixin.perf.mojang_registry_size;

import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import com.google.common.collect.ArrayTable;
import com.google.common.collect.HashBasedTable;
import com.google.common.collect.ImmutableTable;
import com.google.common.collect.Table;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * States without properties end up with an empty mutable neighbour table;
 * swapping in the shared immutable empty table saves that allocation.
 */
@Mixin(StateHolder.class)
@RequiresMod("!vexor")
public class StateHolderMixin {

    @Shadow
    private Table<Property<?>, Comparable<?>, ?> neighbours;

    @Inject(method = "populateNeighbours", at = @At("RETURN"), require = 0)
    private void dynamicfix$shareEmptyNeighbourTable(CallbackInfo ci) {
        boolean replaceable = this.neighbours instanceof ArrayTable
                || this.neighbours instanceof HashBasedTable;
        if (replaceable && this.neighbours.isEmpty()) {
            this.neighbours = ImmutableTable.of();
        }
    }
}
