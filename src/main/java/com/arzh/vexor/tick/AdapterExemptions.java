package com.arzh.vexor.tick;

/**
 * Lane 10: exemption reasons the Minecraft adapter can see but
 * {@link EntityFacts} has no flag for. Kept as plain booleans so the
 * policy ("any one reason means always run") is unit-testable without
 * Minecraft types; the adapter only fills the fields.
 *
 * <p>Structural exemptions already in {@link EntityFacts} (player, boss,
 * named, leashed, in-vehicle, recently hurt) are not repeated here.
 *
 * @param notAlive      dead/dying or removed: death animation and loot
 *                      drops must tick; hiding a corpse render is wrong
 * @param hasTarget     mob currently targeting something: in combat,
 *                      skipping desyncs the fight
 * @param persistent    persistence-required mob (traded villager, etc.)
 * @param tamed         tamed animal: someone's pet, never freeze it
 * @param baby          baby animal: growth timer, and usually near a farm
 * @param projectile    arrow/trident/etc.: fast, short-lived, physics
 * @param itemLike      dropped item / experience orb: despawn and merge
 *                      timers are gameplay
 * @param timedBlock    primed TNT / falling block: fuse/gravity timers
 * @param vehicleClass  boat/minecart class even with no passenger: a
 *                      player's parked transport must not vanish/freeze
 * @param airborne      not on ground and not in fluid: a skipped tick
 *                      leaves it visibly hanging mid-air
 * @param glowing       glowing/outlined: something is highlighting it
 *                      on purpose, render must not hide it
 */
public record AdapterExemptions(
        boolean notAlive,
        boolean hasTarget,
        boolean persistent,
        boolean tamed,
        boolean baby,
        boolean projectile,
        boolean itemLike,
        boolean timedBlock,
        boolean vehicleClass,
        boolean airborne,
        boolean glowing) {

    public static final AdapterExemptions NONE = new AdapterExemptions(
            false, false, false, false, false, false,
            false, false, false, false, false);

    /** True if any single reason exempts the entity from all skipping. */
    public boolean anyExempt() {
        return notAlive || hasTarget || persistent || tamed || baby
                || projectile || itemLike || timedBlock || vehicleClass
                || airborne || glowing;
    }
}
