package com.arzh.vexor.tick;

import java.util.HashMap;
import java.util.Map;

/**
 * Lane 10: last-damage game tick per entity id, fed by the damage event
 * on the server thread, read by the tick gate on the same thread.
 * {@link EntityFacts#lastHurtTick} is compared against game time, and
 * vanilla's own hurt timestamps are entity-tick based, so the adapter
 * cannot just copy one across; this tracker keeps both sides in game
 * time. The client render gate does not use this (it reads the local
 * hurt flash instead), so no cross-thread access happens.
 *
 * <p>Bounded: entries older than the hurt window are pruned on record,
 * entity-leave removes its entry, and a hard cap stops recording new
 * ids rather than growing without limit. Losing a hurt record only
 * loses the exemption for that entity (it may be throttled while far
 * away); it never causes a crash or a wrong-direction skip of an
 * exempt-flagged entity. Not thread-safe by design, like
 * {@link TickCoordinator}.
 */
public final class HurtTracker {

    /** Hard cap on tracked ids; far above any sane hurt-window population. */
    public static final int MAX_TRACKED = 4096;

    private final long windowTicks;
    private final Map<Long, Long> lastHurtById = new HashMap<>();

    public HurtTracker(long windowTicks) {
        if (windowTicks < 0) {
            throw new IllegalArgumentException("window must be >= 0");
        }
        this.windowTicks = windowTicks;
    }

    /** Record damage at {@code nowTick} (game time). */
    public void record(long entityId, long nowTick) {
        prune(nowTick);
        if (lastHurtById.size() >= MAX_TRACKED
                && !lastHurtById.containsKey(entityId)) {
            return;
        }
        lastHurtById.put(entityId, nowTick);
    }

    /**
     * Game tick of last recorded damage, or {@code Long.MIN_VALUE} if
     * none/expired — exactly the sentinel {@link EntityFacts} expects.
     */
    public long lastHurtTick(long entityId, long nowTick) {
        Long hurt = lastHurtById.get(entityId);
        if (hurt == null) {
            return Long.MIN_VALUE;
        }
        if (nowTick - hurt > windowTicks && nowTick >= hurt) {
            lastHurtById.remove(entityId);
            return Long.MIN_VALUE;
        }
        return hurt;
    }

    /** Drop one entity (it left the level). */
    public void forget(long entityId) {
        lastHurtById.remove(entityId);
    }

    /** Drop everything (level unload / config reload). */
    public void clear() {
        lastHurtById.clear();
    }

    public int size() {
        return lastHurtById.size();
    }

    private void prune(long nowTick) {
        if (lastHurtById.size() < 64) {
            return;
        }
        lastHurtById.values().removeIf(
                hurt -> nowTick >= hurt && nowTick - hurt > windowTicks);
    }
}
