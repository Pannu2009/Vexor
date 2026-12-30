package com.arzh.vexor.chronictick.util;

import com.arzh.vexor.chronictick.util.PrimitiveCollections.LongList;
import com.arzh.vexor.chronictick.util.PrimitiveCollections.LongSet;
import com.arzh.vexor.chronictick.util.PrimitiveCollections.LongToIntMap;

/**
 * Change/dirty tracking primitives (spec sections 4.1, 4.3, 5.1, 6.1,
 * 6.2). The pattern they all serve: skip work only when nothing it
 * depends on has changed, and wake exactly when a relevant change
 * arrives. When in doubt the caller does the work — these types make
 * "has anything changed?" cheap to ask, they never guess the answer.
 *
 * <p>All ids/positions are {@code long}s (packed positions from
 * {@link PackedPos}, entity ids, or caller-assigned keys). None of
 * these types is thread-safe.
 */
public final class ChangeTracker {

    private ChangeTracker() {
    }

    /**
     * Monotonic version counter. A consumer records {@link #version()}
     * when it last did its work and later asks {@link #changedSince};
     * any {@link #markChanged()} in between invalidates its cache.
     */
    public static final class Versioned {
        private long version;

        public long version() {
            return version;
        }

        public void markChanged() {
            version++;
        }

        public boolean changedSince(long seenVersion) {
            return version != seenVersion;
        }
    }

    /**
     * Set of dirty packed positions with a version stamp. Consumers
     * either poll {@link #isDirty(long)} for one position or
     * {@link #drainInto} the whole set once per tick phase.
     */
    public static final class DirtyPositions {
        private final LongSet dirty = new LongSet();
        private final Versioned version = new Versioned();

        public void markDirty(long packedPos) {
            if (dirty.add(packedPos)) {
                version.markChanged();
            }
        }

        public boolean isDirty(long packedPos) {
            return dirty.contains(packedPos);
        }

        public boolean anyDirty() {
            return !dirty.isEmpty();
        }

        public int size() {
            return dirty.size();
        }

        public long version() {
            return version.version();
        }

        /** Moves every dirty position into {@code out} (appended) and clears the set. */
        public void drainInto(LongList out) {
            dirty.forEach(out::add);
            dirty.clear();
        }

        public void clear() {
            dirty.clear();
        }
    }

    /**
     * Maintained per-section occupancy counters (spec section 4.3):
     * "is this section empty / how full is it" answered from a counter
     * updated on each change instead of a rescan. Counts never go
     * negative; removing from an empty section is a caller bug and
     * throws rather than silently drifting from the true answer.
     */
    public static final class SectionOccupancy {
        private final LongToIntMap counts = new LongToIntMap();
        private long total;

        public void add(long packedSection) {
            add(packedSection, 1);
        }

        public void add(long packedSection, int amount) {
            if (amount <= 0) {
                throw new IllegalArgumentException("amount must be positive");
            }
            counts.addTo(packedSection, amount);
            total += amount;
        }

        public void remove(long packedSection) {
            remove(packedSection, 1);
        }

        public void remove(long packedSection, int amount) {
            if (amount <= 0) {
                throw new IllegalArgumentException("amount must be positive");
            }
            int current = counts.getOrDefault(packedSection, 0);
            if (current < amount) {
                throw new IllegalStateException(
                        "section occupancy underflow: removing " + amount
                                + " from section holding " + current);
            }
            if (current == amount) {
                counts.remove(packedSection);
            } else {
                counts.put(packedSection, current - amount);
            }
            total -= amount;
        }

        /** Bulk-edit helper: set a section's count directly (explosions, /fill). */
        public void setCount(long packedSection, int count) {
            if (count < 0) {
                throw new IllegalArgumentException("count must not be negative");
            }
            int current = counts.getOrDefault(packedSection, 0);
            if (count == 0) {
                counts.remove(packedSection);
            } else {
                counts.put(packedSection, count);
            }
            total += count - current;
        }

        public int count(long packedSection) {
            return counts.getOrDefault(packedSection, 0);
        }

        public boolean isEmpty(long packedSection) {
            return count(packedSection) == 0;
        }

        public int occupiedSections() {
            return counts.size();
        }

        public long total() {
            return total;
        }

        public void clear() {
            counts.clear();
            total = 0;
        }
    }

    /**
     * Sleep/wake registry for idle block entities and hoppers (spec
     * sections 6.1, 6.2): a registered id sleeps until {@link #wake}
     * is called for it (neighbour changed, item arrived, redstone
     * toggled). Waking an unknown or already-awake id is harmless.
     * Newly registered ids start awake so first-tick work always runs.
     */
    public static final class WakeRegistry {
        private final LongSet registered = new LongSet();
        private final LongSet sleeping = new LongSet();

        public void register(long id) {
            registered.add(id);
        }

        public void unregister(long id) {
            registered.remove(id);
            sleeping.remove(id);
        }

        public boolean isRegistered(long id) {
            return registered.contains(id);
        }

        /** Put a registered id to sleep; unregistered ids are ignored. */
        public void sleep(long id) {
            if (registered.contains(id)) {
                sleeping.add(id);
            }
        }

        public void wake(long id) {
            sleeping.remove(id);
        }

        public void wakeAll() {
            sleeping.clear();
        }

        /** True when the id should do its tick work (registered and not sleeping). */
        public boolean isAwake(long id) {
            return registered.contains(id) && !sleeping.contains(id);
        }

        public boolean isSleeping(long id) {
            return sleeping.contains(id);
        }

        public int registeredCount() {
            return registered.size();
        }

        public int sleepingCount() {
            return sleeping.size();
        }

        /** Appends every awake id to {@code out}; order is unspecified. */
        public void collectAwake(LongList out) {
            registered.forEach(id -> {
                if (!sleeping.contains(id)) {
                    out.add(id);
                }
            });
        }
    }
}
