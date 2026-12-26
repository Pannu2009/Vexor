package com.arzh.vexor.tick;

/**
 * Plain facts about one entity, supplied by the Minecraft adapter.
 * No Minecraft types: this module is common code and unit-testable.
 *
 * @param entityId        stable id used only for deterministic staggering
 * @param distanceSquared squared distance to nearest relevant viewer;
 *                        NaN/negative is invalid and fails open (run)
 * @param lastHurtTick    game tick of last damage, or {@code Long.MIN_VALUE}
 *                        if never hurt
 * @param player          exemption: player
 * @param boss            exemption: boss-class entity
 * @param named           exemption: has a custom name
 * @param leashed         exemption: on a leash
 * @param inVehicle       exemption: riding, or carrying a passenger
 */
public record EntityFacts(
        long entityId,
        double distanceSquared,
        long lastHurtTick,
        boolean player,
        boolean boss,
        boolean named,
        boolean leashed,
        boolean inVehicle) {

    /** Facts with no exemption flags and never hurt. */
    public static EntityFacts plain(long entityId, double distanceSquared) {
        return new EntityFacts(entityId, distanceSquared, Long.MIN_VALUE,
                false, false, false, false, false);
    }

    /** True if any structural exemption flag is set. */
    public boolean hasExemptionFlag() {
        return player || boss || named || leashed || inVehicle;
    }

    /**
     * True if hurt within {@code windowTicks} of {@code nowTick}
     * (inclusive at the edge). Future hurt ticks (clock weirdness) count
     * as recently hurt: fail open toward running.
     */
    public boolean recentlyHurt(long nowTick, long windowTicks) {
        if (lastHurtTick == Long.MIN_VALUE) {
            return false;
        }
        long age = nowTick - lastHurtTick;
        return age < 0 || age <= windowTicks;
    }
}
