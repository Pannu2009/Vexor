package com.arzh.vexor.chronictick.ai;

/**
 * Facts about one mob that decide whether AI work may ever be skipped for it
 * (spec section 5.1, edge cases).
 *
 * <p>Any mob a player is interacting with, and every category the spec lists
 * as an edge case, is "protected": sense scans and goal evaluation for it are
 * never skipped or served from a cache, no matter what a cache contains.
 * Unknown facts must be passed as {@code true} by the caller (when in doubt,
 * do the work).
 */
public record MobContext(
        long entityId,
        boolean named,
        boolean persistent,
        boolean riding,
        boolean leashed,
        boolean baby,
        boolean scheduledVillager,
        boolean raidParticipant,
        boolean playerInteracting,
        boolean atSimulationEdge) {

    public static MobContext ordinary(long entityId) {
        return new MobContext(entityId, false, false, false, false, false, false, false, false, false);
    }

    public boolean protectedFromAiSkip() {
        return named || persistent || riding || leashed || baby
                || scheduledVillager || raidParticipant || playerInteracting || atSimulationEdge;
    }
}
