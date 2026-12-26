package com.arzh.vexor.culling;

import java.util.Objects;

/**
 * Immutable per-entity snapshot the caller builds each frame.
 * exempt = must always draw (glowing/outlined, boss, local player, ...).
 */
public record EntityProbe(long entityId, BoundsBox bounds, boolean exempt) {
    public EntityProbe { Objects.requireNonNull(bounds, "bounds"); }
}
