package com.arzh.vexor.orbmerge.platform;

import com.arzh.vexor.orbmerge.api.events.RepairAmount;
import com.arzh.vexor.orbmerge.api.events.RepairAmountEvent;
import com.arzh.vexor.orbmerge.api.events.ValueAmount;
import com.arzh.vexor.orbmerge.api.events.ValueAmountEvent;
import com.mojang.datafixers.util.Either;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;

/** Posts OrbMerge's value/repair events on the NeoForge event bus. */
public class NeoForgeEventBridge implements EventBridge {

    @Override
    public Either<ValueAmount, Integer> fireValue(Player player, int value) {
        return Either.left(NeoForge.EVENT_BUS.post(new ValueAmountEvent(player, value)));
    }

    @Override
    public Either<RepairAmount, Integer> fireRepair(Player player, int value) {
        return Either.left(NeoForge.EVENT_BUS.post(new RepairAmountEvent(player, value)));
    }
}
