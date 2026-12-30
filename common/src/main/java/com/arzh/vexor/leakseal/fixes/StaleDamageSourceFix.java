package com.arzh.vexor.leakseal.fixes;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * A living entity keeps a reference to its last damage source, and through it
 * to whatever dealt the damage, long after the hit. Reading the source back
 * on a slow cadence lets the game expire that reference instead of pinning
 * the attacker (and its level) in memory.
 */
public final class StaleDamageSourceFix {

    /** Check roughly every two seconds of entity life, staggered by age. */
    private static final int CHECK_INTERVAL_TICKS = 41;

    public StaleDamageSourceFix() {
        NeoForge.EVENT_BUS.addListener(this::onEntityTicked);
    }

    private void onEntityTicked(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (entity.tickCount % CHECK_INTERVAL_TICKS == 0
                && entity instanceof LivingEntity living) {
            living.getLastDamageSource();
        }
    }
}
