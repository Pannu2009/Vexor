package com.arzh.vexor.orbmerge;

import java.util.function.BiPredicate;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;

/**
 * OrbMerge: experience orbs merge into one entity that remembers how many
 * orbs of each value it holds, so pickup, mending repair and XP events all
 * behave as if the orbs had stayed separate. Original Vexor code.
 */
public final class OrbMerge {

    public static final Logger LOGGER = LogManager.getLogger("vexor-Orbs");

    /**
     * Pickup gate. Returns true when a listener cancelled the pickup, in
     * which case vanilla handling proceeds. Replaced by the NeoForge init
     * with a real event post; the default never cancels.
     */
    public static BiPredicate<Player, ExperienceOrb> pickupCancelled = (player, orb) -> false;

    private OrbMerge() {
    }
}
