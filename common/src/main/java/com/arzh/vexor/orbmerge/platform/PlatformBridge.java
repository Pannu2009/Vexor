package com.arzh.vexor.orbmerge.platform;

import net.minecraft.world.item.ItemStack;

/** Platform specifics OrbMerge needs; defaults match vanilla behaviour. */
public interface PlatformBridge {

    /** Fraction of an orb's value an item converts into durability repair. */
    default float repairRatio(ItemStack stack) {
        return 1.0F;
    }
}
