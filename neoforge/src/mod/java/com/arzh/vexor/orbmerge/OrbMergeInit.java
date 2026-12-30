package com.arzh.vexor.orbmerge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;

/** Wires OrbMerge's pickup gate to the NeoForge XP pickup event. */
public final class OrbMergeInit {

    private OrbMergeInit() {
    }

    public static void init(IEventBus bus, ModContainer modContainer) {
        OrbMerge.pickupCancelled = (player, orb) ->
            NeoForge.EVENT_BUS.post(new PlayerXpEvent.PickupXp(player, orb)).isCanceled();
    }
}
