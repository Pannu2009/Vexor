package com.arzh.vexor.orbmerge.api.events;

import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;

/** NeoForge event carrying one orb's repair amount; listeners may rewrite it. */
public class RepairAmountEvent extends Event implements RepairAmount {

    private final Player player;
    private int amount;

    public RepairAmountEvent(Player player, int amount) {
        this.player = player;
        this.amount = amount;
    }

    @Override
    public void setAmount(int amount) {
        this.amount = amount;
    }

    @Override
    public int amount() {
        return amount;
    }

    @Override
    public Player player() {
        return player;
    }
}
