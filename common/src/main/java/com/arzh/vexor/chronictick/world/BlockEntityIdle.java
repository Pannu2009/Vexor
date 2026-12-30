package com.arzh.vexor.chronictick.world;

/**
 * Idle skipping for ticking block entities other than hoppers
 * (spec 6.2): furnaces, brewing stands, beacons, conduits.
 *
 * Each model keeps exact vanilla-style timings — the tick an item
 * finishes smelting/brewing and the tick an effect is applied must not
 * move. Skipping happens only in states where a tick provably changes
 * nothing, and every relevant change wakes the entity.
 */
public final class BlockEntityIdle {
    private BlockEntityIdle() {}

    /**
     * Furnace model. Burns fuel only while there is smeltable input and
     * room in the output; cook progress advances only while burning.
     * If fuel runs out mid-cook, progress decays back at double rate
     * (observable vanilla-style behaviour) rather than resetting.
     */
    public static final class Furnace {
        private int burnTicksRemaining;
        private int cookProgress;
        private final int cookTotal;
        private boolean hasInput, outputRoom, fuelAvailable;
        private boolean asleep;

        public Furnace(int cookTotalTicks) {
            if (cookTotalTicks < 1) throw new IllegalArgumentException("cookTotal");
            this.cookTotal = cookTotalTicks;
        }

        public void setState(boolean hasInput, boolean outputRoom,
                             boolean fuelAvailable) {
            if (this.hasInput != hasInput || this.outputRoom != outputRoom
                    || this.fuelAvailable != fuelAvailable) {
                this.hasInput = hasInput;
                this.outputRoom = outputRoom;
                this.fuelAvailable = fuelAvailable;
                asleep = false; // wake on any relevant change (spec 6.2)
            }
        }

        /** Light one fuel item worth {@code burnTicks}; wakes the furnace. */
        public void addFuel(int burnTicks) {
            if (burnTicks > 0) { burnTicksRemaining += burnTicks; asleep = false; }
        }

        public boolean burning() { return burnTicksRemaining > 0; }
        public int cookProgress() { return cookProgress; }
        public boolean asleep() { return asleep; }

        /**
         * One tick.
         * @param fuelBurnTicks burn value of the next fuel item, used
         *        only when the furnace decides to light it; 0 = none.
         * @return true on the exact tick an item finishes cooking.
         */
        public boolean tick(int fuelBurnTicks) {
            boolean canSmelt = hasInput && outputRoom;
            if (!canSmelt && burnTicksRemaining == 0 && cookProgress == 0) {
                asleep = true;      // idle: nothing can change this tick
                return false;
            }
            asleep = false;
            if (burnTicksRemaining == 0 && canSmelt && fuelAvailable
                    && fuelBurnTicks > 0) {
                burnTicksRemaining = fuelBurnTicks;
            }
            if (burnTicksRemaining > 0) {
                burnTicksRemaining--;
                if (canSmelt) {
                    cookProgress++;
                    if (cookProgress >= cookTotal) {
                        cookProgress = 0;
                        return true;
                    }
                }
            } else if (cookProgress > 0) {
                cookProgress = Math.max(0, cookProgress - 2);
            }
            return false;
        }
    }

    /**
     * Brewing stand model: a brew cycle runs a fixed number of ticks
     * once started and completes on one exact tick. Idle stands with no
     * ingredient or no bottles do no per-tick work.
     */
    public static final class BrewingStand {
        public static final int BREW_TICKS = 400;
        private int brewTicksRemaining;
        private boolean hasIngredient, hasBottles, hasFuel;
        private boolean asleep;

        public void setState(boolean hasIngredient, boolean hasBottles,
                             boolean hasFuel) {
            if (this.hasIngredient != hasIngredient
                    || this.hasBottles != hasBottles
                    || this.hasFuel != hasFuel) {
                this.hasIngredient = hasIngredient;
                this.hasBottles = hasBottles;
                this.hasFuel = hasFuel;
                asleep = false;
                // Losing the ingredient mid-brew cancels the cycle.
                if (!hasIngredient) brewTicksRemaining = 0;
            }
        }

        public boolean brewing() { return brewTicksRemaining > 0; }
        public boolean asleep() { return asleep; }
        public int ticksRemaining() { return brewTicksRemaining; }

        /** @return true on the exact tick the brew completes. */
        public boolean tick() {
            if (brewTicksRemaining == 0) {
                if (hasIngredient && hasBottles && hasFuel) {
                    brewTicksRemaining = BREW_TICKS;
                    asleep = false;
                } else {
                    asleep = true;
                    return false;
                }
            }
            asleep = false;
            brewTicksRemaining--;
            return brewTicksRemaining == 0;
        }
    }

    /**
     * Beacon / conduit style periodic effect applier: applies on a
     * fixed period anchored to an absolute tick, so skipping idle ticks
     * can never shift the application tick (spec 6.2). Range checks are
     * only needed on application ticks, or when membership changes.
     */
    public static final class PeriodicEffect {
        private final int periodTicks;
        private final long anchorTick;
        private boolean active;        // pyramid valid / conduit formed
        private boolean targetsInRange;
        private boolean asleep;

        public PeriodicEffect(int periodTicks, long anchorTick) {
            if (periodTicks < 1) throw new IllegalArgumentException("period");
            this.periodTicks = periodTicks;
            this.anchorTick = anchorTick;
        }

        public void setState(boolean active, boolean targetsInRange) {
            if (this.active != active || this.targetsInRange != targetsInRange) {
                this.active = active;
                this.targetsInRange = targetsInRange;
                asleep = false;
            }
        }

        public boolean isApplicationTick(long tick) {
            return tick >= anchorTick
                    && (tick - anchorTick) % periodTicks == 0;
        }

        /** Next tick at or after {@code tick} when the effect applies. */
        public long nextApplicationTick(long tick) {
            if (tick <= anchorTick) return anchorTick;
            long rem = (tick - anchorTick) % periodTicks;
            return rem == 0 ? tick : tick + (periodTicks - rem);
        }

        public boolean asleep() { return asleep; }

        /**
         * One tick.
         * @return true when the effect must be applied this tick.
         */
        public boolean tick(long tick) {
            if (!active || !targetsInRange) { asleep = true; return false; }
            asleep = false;
            return isApplicationTick(tick);
        }
    }

    /**
     * Generic idle gate for any ticking block entity: the caller states
     * whether this tick could change anything; the gate counts skipped
     * ticks for profiling and forces a wake after a bounded sleep so a
     * missed change notification can never sleep forever. The bound is
     * a safety net only — correct callers wake on change long before it.
     */
    public static final class IdleGate {
        private final int maxSleepTicks;
        private int sleptTicks;
        private long totalSkipped;

        public IdleGate(int maxSleepTicks) {
            if (maxSleepTicks < 1) throw new IllegalArgumentException("maxSleep");
            this.maxSleepTicks = maxSleepTicks;
        }

        /**
         * @param couldChange caller's proof input: false means this tick
         *        provably changes nothing.
         * @return true when the entity should do its tick work.
         */
        public boolean shouldTick(boolean couldChange) {
            if (couldChange) { sleptTicks = 0; return true; }
            if (sleptTicks >= maxSleepTicks) { sleptTicks = 0; return true; }
            sleptTicks++;
            totalSkipped++;
            return false;
        }

        public void wake() { sleptTicks = 0; }
        public long totalSkipped() { return totalSkipped; }
    }
}
