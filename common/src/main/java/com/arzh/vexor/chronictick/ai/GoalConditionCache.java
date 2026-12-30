package com.arzh.vexor.chronictick.ai;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Memoizes goal/brain condition results whose inputs have not changed
 * (spec section 5.1).
 *
 * <p>Parity contract: the caller supplies an {@code inputVersion} that must
 * change whenever anything the condition reads changes (target, inventory,
 * home position, and so on). If the caller cannot produce such a version,
 * it must not use this cache for that condition. A condition that also
 * depends on the current tick (cooldowns, schedules, randomness drawn per
 * tick) must be marked {@code timeSensitive}; those results are only reused
 * within the same tick. Protected mobs (see {@link MobContext}) are never
 * served from the cache.
 *
 * <p>The supplier must be a pure query: evaluating it extra times, or not
 * evaluating it because a cached answer was reused, must be unobservable.
 */
public final class GoalConditionCache {

    private record Key(long entityId, int goalId) {
    }

    private record Entry(boolean result, long inputVersion, long tick) {
    }

    private final int maxEntries;
    private final Map<Key, Entry> entries = new HashMap<>();
    private long hits;
    private long misses;

    public GoalConditionCache(int maxEntries) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive");
        }
        this.maxEntries = maxEntries;
    }

    public boolean evaluate(
            AiConfig config,
            MobContext mob,
            int goalId,
            long inputVersion,
            long currentTick,
            boolean timeSensitive,
            BooleanSupplier condition) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(mob, "mob");
        Objects.requireNonNull(condition, "condition");

        if (!config.canCacheGoalConditions() || mob.protectedFromAiSkip()) {
            misses++;
            return condition.getAsBoolean();
        }

        Key key = new Key(mob.entityId(), goalId);
        Entry cached = entries.get(key);
        if (cached != null
                && cached.inputVersion() == inputVersion
                && (!timeSensitive || cached.tick() == currentTick)) {
            hits++;
            return cached.result();
        }

        misses++;
        boolean result = condition.getAsBoolean();
        if (entries.size() >= maxEntries && !entries.containsKey(key)) {
            // Dropping everything is always parity-safe; a smarter eviction
            // policy is not worth any risk of keeping a stale entry.
            entries.clear();
        }
        entries.put(key, new Entry(result, inputVersion, currentTick));
        return result;
    }

    /** Forget every condition of one mob, e.g. when it is removed or retargeted. */
    public void invalidateMob(long entityId) {
        entries.keySet().removeIf(key -> key.entityId() == entityId);
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }

    public long hits() {
        return hits;
    }

    public long misses() {
        return misses;
    }
}
