package com.arzh.vexor.orbmerge.api.events;

import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;

/** NeoForge event carrying one orb value; listeners may rewrite it. */
public class ValueAmountEvent extends Event implements ValueAmount {

    private final Player player;
    private int amount;

    public ValueAmountEvent(Player player, int amount) {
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
