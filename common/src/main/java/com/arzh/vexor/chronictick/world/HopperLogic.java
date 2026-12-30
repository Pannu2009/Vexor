package com.arzh.vexor.chronictick.world;

import java.util.HashMap;
import java.util.Map;

/**
 * Hopper and item-transfer logic (spec 6.1).
 *
 * Observable contract kept identical to vanilla-style transfer:
 * one item per transfer, an 8-tick cooldown after a successful move,
 * redstone locking stops both push and pull, slot scan order is
 * first-to-last, and no item is ever duplicated or lost — a transfer
 * either moves exactly one item or changes nothing.
 *
 * Skipping is proof-based: a hopper may sleep only while source,
 * destination, lock and cooldown states provably cannot change the
 * outcome, and any relevant change notification wakes it.
 */
public final class HopperLogic {
    private HopperLogic() {}

    public static final int COOLDOWN_TICKS = 8;
    public static final int HOPPER_SLOTS = 5;

    /**
     * One item stack. {@code componentsKey} stands in for NBT/component
     * identity: stacks merge only when id and components both match
     * (spec 6.1 edge case).
     */
    public record Stack(String itemId, int count, int maxStack,
                        String componentsKey) {
        public Stack {
            if (itemId == null || itemId.isEmpty())
                throw new IllegalArgumentException("itemId");
            if (maxStack < 1) throw new IllegalArgumentException("maxStack");
            if (count < 0 || count > maxStack)
                throw new IllegalArgumentException("count " + count);
            if (componentsKey == null) componentsKey = "";
        }
        public boolean isEmpty() { return count == 0; }
        public boolean isFull() { return count >= maxStack; }
        public boolean sameKind(Stack other) {
            return other != null && itemId.equals(other.itemId)
                    && componentsKey.equals(other.componentsKey)
                    && maxStack == other.maxStack;
        }
        public Stack withCount(int n) {
            return new Stack(itemId, n, maxStack, componentsKey);
        }
        public static Stack empty() { return new Stack("air", 0, 64, ""); }
    }

    /** Minimal inventory contract the transfer logic works against. */
    public interface Inventory {
        int slots();
        Stack get(int slot);
        void set(int slot, Stack stack);
        /** Sided access (furnaces etc.): may this slot be pulled from? */
        default boolean canExtract(int slot) { return true; }
        /** Sided access: may this stack be inserted into this slot? */
        default boolean canInsert(int slot, Stack stack) { return true; }
        /** Bumped on every mutation; caches key off this (spec 6.1). */
        long version();
    }

    /** Plain array-backed inventory; version bumps on every real change. */
    public static final class SimpleInventory implements Inventory {
        private final Stack[] stacks;
        private long version;
        public SimpleInventory(int slots) {
            stacks = new Stack[slots];
            java.util.Arrays.fill(stacks, Stack.empty());
        }
        @Override public int slots() { return stacks.length; }
        @Override public Stack get(int slot) { return stacks[slot]; }
        @Override public void set(int slot, Stack stack) {
            Stack next = (stack == null || stack.isEmpty())
                    ? Stack.empty() : stack;
            if (!next.equals(stacks[slot])) { stacks[slot] = next; version++; }
        }
        @Override public long version() { return version; }

        public boolean isEmpty() {
            for (Stack s : stacks) if (!s.isEmpty()) return false;
            return true;
        }
        public boolean isFull() {
            for (Stack s : stacks) if (!s.isFull()) return false;
            return true;
        }
        public int totalItems() {
            int n = 0;
            for (Stack s : stacks) n += s.count();
            return n;
        }
    }

    /**
     * Two inventories viewed as one (double chest): slots of the first
     * half come first, matching the observable scan order.
     */
    public static final class JoinedInventory implements Inventory {
        private final Inventory first, second;
        public JoinedInventory(Inventory first, Inventory second) {
            this.first = first; this.second = second;
        }
        @Override public int slots() { return first.slots() + second.slots(); }
        @Override public Stack get(int slot) {
            return slot < first.slots() ? first.get(slot)
                    : second.get(slot - first.slots());
        }
        @Override public void set(int slot, Stack stack) {
            if (slot < first.slots()) first.set(slot, stack);
            else second.set(slot - first.slots(), stack);
        }
        @Override public boolean canExtract(int slot) {
            return slot < first.slots() ? first.canExtract(slot)
                    : second.canExtract(slot - first.slots());
        }
        @Override public boolean canInsert(int slot, Stack stack) {
            return slot < first.slots() ? first.canInsert(slot, stack)
                    : second.canInsert(slot - first.slots(), stack);
        }
        @Override public long version() {
            return first.version() * 1_000_003L + second.version();
        }
    }

    /** Can one item of {@code moving} enter {@code target} slot content? */
    public static boolean canMergeInto(Stack target, Stack moving) {
        if (moving == null || moving.isEmpty()) return false;
        if (target == null || target.isEmpty()) return true;
        return target.sameKind(moving) && !target.isFull();
    }

    /**
     * Move exactly one item from the first extractable non-empty source
     * slot into the destination, preferring mergeable slots in scan
     * order, then empty slots in scan order. Atomic: on failure nothing
     * changes. Destination may be null (unloaded chunk / no container):
     * that is a clean no-op, never a loss (spec 6.1 edge case).
     * @return true when an item moved.
     */
    public static boolean transferOne(Inventory source, Inventory destination) {
        if (source == null || destination == null) return false;
        for (int s = 0; s < source.slots(); s++) {
            Stack from = source.get(s);
            if (from.isEmpty() || !source.canExtract(s)) continue;
            int target = findTarget(destination, from);
            if (target < 0) continue; // try next source stack kind
            Stack into = destination.get(target);
            destination.set(target, into.isEmpty()
                    ? from.withCount(1) : into.withCount(into.count() + 1));
            source.set(s, from.withCount(from.count() - 1));
            return true;
        }
        return false;
    }

    private static int findTarget(Inventory dest, Stack moving) {
        int firstEmpty = -1;
        for (int d = 0; d < dest.slots(); d++) {
            if (!dest.canInsert(d, moving)) continue;
            Stack into = dest.get(d);
            if (into.isEmpty()) {
                if (firstEmpty < 0) firstEmpty = d;
            } else if (canMergeInto(into, moving)) {
                return d; // merge beats empty slot, in scan order
            }
        }
        return firstEmpty;
    }

    /**
     * Comparator output 0..15 from container fullness: empty is 0, any
     * content gives at least 1, full gives 15, scaled by the average
     * per-slot fill ratio.
     */
    public static int comparatorOutput(Inventory inv) {
        if (inv == null || inv.slots() == 0) return 0;
        double fill = 0;
        boolean any = false;
        for (int i = 0; i < inv.slots(); i++) {
            Stack s = inv.get(i);
            if (!s.isEmpty()) {
                any = true;
                fill += (double) s.count() / s.maxStack();
            }
        }
        if (!any) return 0;
        return 1 + (int) Math.floor((fill / inv.slots()) * 14.0);
    }

    /**
     * Stateful hopper: cooldown, redstone lock, and proof-based sleep.
     * The hopper sleeps only when a transfer attempt provably cannot
     * succeed; {@link #wake()} is called on any neighbour/source/dest
     * change notification, lock change, or cooldown expiry.
     */
    public static final class Hopper {
        private final SimpleInventory own = new SimpleInventory(HOPPER_SLOTS);
        private int cooldown;
        private boolean locked;
        private boolean asleep;
        private long lastSourceVersion = -1, lastDestVersion = -1;
        private long lastOwnVersion = -1;

        public SimpleInventory inventory() { return own; }
        public int cooldown() { return cooldown; }
        public boolean locked() { return locked; }
        public boolean asleep() { return asleep; }

        public void setLocked(boolean locked) {
            if (this.locked != locked) { this.locked = locked; wake(); }
        }
        public void wake() { asleep = false; }

        /**
         * One tick. Pulls from {@code above} (may be null) and pushes
         * into {@code facing} (may be null). Returns true if any item
         * moved. When asleep and nothing relevant changed, returns
         * immediately without scanning inventories.
         */
        public boolean tick(Inventory above, Inventory facing, boolean enabled) {
            if (cooldown > 0) cooldown--;
            if (!enabled) return false; // vanilla path handled by caller
            if (locked) { asleep = true; return false; }

            long srcV = above == null ? -2 : above.version();
            long dstV = facing == null ? -2 : facing.version();
            if (asleep && cooldown == 0
                    && srcV == lastSourceVersion && dstV == lastDestVersion
                    && own.version() == lastOwnVersion) {
                return false; // provably unchanged since last failed attempt
            }
            if (cooldown > 0) return false;

            // Push first, then pull, in the same tick; an item pulled
            // this tick cannot also leave this tick.
            boolean moved = false;
            if (facing != null && !own.isEmpty()) {
                moved = transferOne(own, facing);
            }
            if (above != null && !own.isFull()) {
                moved = transferOne(above, own) || moved;
            }
            if (moved) {
                cooldown = COOLDOWN_TICKS;
                asleep = false;
            } else {
                // Sleep only on proof: empty source for pull, full or
                // absent destination for push, or scan found no merge.
                // Versions recorded here make any later change wake us.
                lastSourceVersion = srcV;
                lastDestVersion = dstV;
                lastOwnVersion = own.version();
                asleep = true;
            }
            return moved;
        }
    }

    /**
     * Neighbour capability lookup cache (spec 6.1): repeated lookups for
     * the same neighbour position return the cached inventory until the
     * neighbour changes, signalled by {@link #neighbourChanged(long)}.
     * A cached "no inventory" answer is stored too, and likewise
     * invalidated on change — a container placed later must be found.
     */
    public static final class NeighbourCache {
        private final WorldConfig config;
        private final Map<Long, Inventory> byPos = new HashMap<>();
        private final java.util.Set<Long> knownEmpty = new java.util.HashSet<>();

        public NeighbourCache(WorldConfig config) {
            this.config = config == null ? new WorldConfig() : config;
        }

        public Inventory lookup(long packedPos,
                                java.util.function.LongFunction<Inventory> resolver) {
            if (!config.neighbourCacheActive()) return resolver.apply(packedPos);
            if (knownEmpty.contains(packedPos)) return null;
            Inventory hit = byPos.get(packedPos);
            if (hit != null) return hit;
            Inventory found = resolver.apply(packedPos);
            if (found == null) knownEmpty.add(packedPos);
            else byPos.put(packedPos, found);
            return found;
        }

        public void neighbourChanged(long packedPos) {
            byPos.remove(packedPos);
            knownEmpty.remove(packedPos);
        }
        public void clear() { byPos.clear(); knownEmpty.clear(); }
        public int size() { return byPos.size() + knownEmpty.size(); }
    }

    /** Merge-answer cache keyed by slot state, invalidated by version. */
    public static final class MergeCache {
        private record Key(String itemId, String components, int targetCount,
                           int targetMax, long inventoryVersion, int slot) {}
        private final Map<Key, Boolean> answers = new HashMap<>();

        public boolean canMerge(Inventory dest, int slot, Stack moving) {
            Stack target = dest.get(slot);
            Key key = new Key(moving.itemId(), moving.componentsKey(),
                    target.count(), target.maxStack(), dest.version(), slot);
            Boolean cached = answers.get(key);
            if (cached != null) return cached;
            boolean answer = canMergeInto(target, moving)
                    && dest.canInsert(slot, moving);
            if (answers.size() > 4096) answers.clear(); // bounded, simple
            answers.put(key, answer);
            return answer;
        }
        public void clear() { answers.clear(); }
        public int size() { return answers.size(); }
    }
}
