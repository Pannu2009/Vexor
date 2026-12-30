package com.arzh.vexor.orbmerge.platform;

import net.minecraft.world.item.ItemStack;

/** NeoForge platform specifics for OrbMerge. */
public class NeoForgePlatformBridge implements PlatformBridge {

    @Override
    public float repairRatio(ItemStack stack) {
        return stack.getXpRepairRatio();
    }
}
