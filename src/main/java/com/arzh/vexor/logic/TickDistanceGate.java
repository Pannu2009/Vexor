package com.arzh.vexor.logic;

/**
 * Block-entity tick distance gate. Skipping ticks changes gameplay, so this
 * is opt-in and constructed DISABLED: disabled answers "tick" for
 * everything, exactly vanilla behaviour. When a user enables it, far
 * entities may skip but every entity still ticks at least once per
 * {@code maxSkipInterval} ticks. Never enabled by presets (config layer).
 */
public final class TickDistanceGate {
    private final LogicGate gate = new LogicGate(false); // default OFF
    private final double maxDistanceSquared;
    private final int maxSkipInterval;

    public TickDistanceGate(double maxDistance, int maxSkipInterval) {
        if (maxDistance < 0) throw new IllegalArgumentException("maxDistance must be >= 0");
        if (maxSkipInterval <= 0) throw new IllegalArgumentException("maxSkipInterval must be positive");
        this.maxDistanceSquared = maxDistance * maxDistance;
        this.maxSkipInterval = maxSkipInterval;
    }

    public LogicGate gate() { return gate; }
    public boolean isEnabled() { return gate.isEnabled(); }
    public void setEnabled(boolean value) { gate.setEnabled(value); }

    /**
     * @param distanceSquared entity distance to nearest player, squared
     * @param ticksSinceLastTick ticks since this entity last ticked
     * @return true if the entity should tick this tick
     */
    public boolean shouldTick(double distanceSquared, int ticksSinceLastTick) {
        if (!gate.isEnabled()) {
            gate.counters().countAllowed();
            return true;
        }
        boolean tick = distanceSquared <= maxDistanceSquared
                || ticksSinceLastTick >= maxSkipInterval;
        if (tick) gate.counters().countAllowed(); else gate.counters().countSkipped();
        return tick;
    }
}
