package com.arzh.vexor.orbmerge.api.events;

import net.minecraft.world.entity.player.Player;

/**
 * View of the repair step for one orb's worth of XP. Listeners may rewrite
 * the amount; whatever remains unspent is handed to the player.
 */
public interface RepairAmount {

    void setAmount(int amount);

    int amount();

    Player player();
}
