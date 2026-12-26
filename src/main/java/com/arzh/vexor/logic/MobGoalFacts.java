package com.arzh.vexor.logic;

/**
 * Plain facts about one mob on one tick, supplied by the platform
 * adapter. No Minecraft types: this module is common code and
 * unit-testable, like {@code com.arzh.vexor.tick.EntityFacts}.
 *
 * <p>Every boolean here is an exemption: if any is set, the mob always
 * runs its AI step. The list is deliberately wide because the
 * event-based wiring (lane 12) can only hold the mob's whole AI step,
 * not just its goal scan, so anything a player could notice, anything
 * in combat, and anything another system is actively driving is kept
 * out of the throttle entirely.
 *
 * @param entityKey        stable key for phase staggering and per-mob
 *                         state (adapter: hash of the entity UUID)
 * @param distanceSquared  squared distance to nearest player;
 *                         NaN/negative is invalid and fails open (run);
 *                         {@code Double.MAX_VALUE} means "no player"
 * @param lastHurtTick     game tick of last damage, or
 *                         {@code Long.MIN_VALUE} if never/unknown
 * @param hasTarget        exemption: mob currently has an attack target
 * @param named            exemption: has a custom name
 * @param leashed          exemption: on a leash
 * @param inVehicle        exemption: riding, or carrying a passenger
 * @param boss             exemption: boss-class mob
 * @param persistenceRequired exemption: persistence-required (named,
 *                         tamed, traded-with, or otherwise kept) mob
 * @param brainDriven      exemption: brain/activity-driven mob or
 *                         deny-listed type; its AI is not goal-selector
 *                         work and is not throttled by this lane
 * @param originallyNoAi   exemption: AI was already disabled by
 *                         something else; never touch such a mob
 * @param inFluidOrOnFire  exemption: in water/lava or burning; float/
 *                         swim/escape behaviour must not stall
 * @param navigating       exemption: a path is actively being followed;
 *                         holding the AI step would stall movement
 */
public record MobGoalFacts(
        long entityKey,
        double distanceSquared,
        long lastHurtTick,
        boolean hasTarget,
        boolean named,
        boolean leashed,
        boolean inVehicle,
        boolean boss,
        boolean persistenceRequired,
        boolean brainDriven,
        boolean originallyNoAi,
        boolean inFluidOrOnFire,
        boolean navigating) {

    /** Facts with no exemption flags and never hurt. */
    public static MobGoalFacts plain(long entityKey, double distanceSquared) {
        return new MobGoalFacts(entityKey, distanceSquared, Long.MIN_VALUE,
                false, false, false, false, false, false, false, false,
                false, false);
    }

    /** True if any structural exemption flag is set. */
    public boolean hasExemptionFlag() {
        return hasTarget || named || leashed || inVehicle || boss
                || persistenceRequired || brainDriven || originallyNoAi
                || inFluidOrOnFire || navigating;
    }

    /**
     * True if hurt within {@code windowTicks} of {@code nowTick}
     * (inclusive at the edge). Future hurt ticks (clock weirdness)
     * count as recently hurt: fail open toward running.
     */
    public boolean recentlyHurt(long nowTick, long windowTicks) {
        if (lastHurtTick == Long.MIN_VALUE) {
            return false;
        }
        long age = nowTick - lastHurtTick;
        return age < 0 || age <= windowTicks;
    }
}
