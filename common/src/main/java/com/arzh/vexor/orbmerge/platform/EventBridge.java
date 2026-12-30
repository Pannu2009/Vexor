package com.arzh.vexor.orbmerge.platform;

import com.arzh.vexor.orbmerge.api.events.RepairAmount;
import com.arzh.vexor.orbmerge.api.events.ValueAmount;
import com.mojang.datafixers.util.Either;
import net.minecraft.world.entity.player.Player;

/**
 * Platform hook for XP events. Either side may answer: an event object
 * whose amount listeners could rewrite, or a plain amount when the
 * platform has no event for it.
 */
public interface EventBridge {

    Either<ValueAmount, Integer> fireValue(Player player, int value);

    Either<RepairAmount, Integer> fireRepair(Player player, int value);
}
