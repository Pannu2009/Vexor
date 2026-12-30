package com.arzh.vexor.orbmerge.api.events;

import net.minecraft.world.entity.player.Player;

/**
 * View of one orb value before pickup pays it out. Listeners may rewrite
 * the amount each orb of this value is worth.
 */
public interface ValueAmount {

    void setAmount(int amount);

    int amount();

    Player player();
}
